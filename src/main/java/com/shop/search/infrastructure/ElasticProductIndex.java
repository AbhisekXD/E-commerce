package com.shop.search.infrastructure;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.VersionType;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import com.shop.common.event.ProductChangedEvent;
import com.shop.common.exception.AppException;
import com.shop.common.exception.ErrorCode;
import com.shop.common.tenant.TenantContext;
import com.shop.search.application.ProductIndex;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.client.ResponseException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** One index for all shops behind an alias. Every query carries the shop's filter, set here and nowhere else. */
@Component
@EnableConfigurationProperties(SearchProperties.class)
@RequiredArgsConstructor
@Slf4j
class ElasticProductIndex implements ProductIndex {

  private static final int CONFLICT = 409;
  private static final int NOT_FOUND = 404;
  private static final String MAPPING = "elasticsearch/products-v1.json";

  private final ElasticsearchClient elastic;
  private final SearchProperties properties;

  static class SearchUnavailableException extends AppException {
    private static final long serialVersionUID = 1L;

    SearchUnavailableException(Exception cause) {
      super(ErrorCode.SERVICE_UNAVAILABLE, "Search is not available right now, please try again shortly", null);
      initCause(cause);
    }
  }

  record ProductDocument(String tenantId, Long productId, String slug, String name, String description,
      Long categoryId, String categoryName, boolean active, BigDecimal minPrice, BigDecimal maxPrice,
      String imageUrl) {}

  @Override
  public void save(ProductChangedEvent p) {
    String tenant = TenantContext.require().toString();
    var document = new ProductDocument(tenant, p.productId(), p.slug(), p.name(), p.description(), p.categoryId(),
        p.categoryName(), p.active(), p.minPrice(), p.maxPrice(), p.imageUrl());
    try {
      try {
        write(tenant, document, p.version());
      } catch (ElasticsearchException e) {
        if (e.status() != NOT_FOUND) {
          throw e;
        }
        createIndex(); // first product ever, or the cluster lost its data
        write(tenant, document, p.version());
      }
    } catch (ResponseException e) { // the client reports a conflict this way, not as ElasticsearchException
      if (e.getResponse().getStatusLine().getStatusCode() != CONFLICT) {
        throw new UncheckedIOException(e);
      }
      log.debug("Product {} is already indexed with a newer version", p.productId());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** require_alias: otherwise a missing alias would silently become an index with guessed field types. */
  private void write(String tenant, ProductDocument document, long version) throws IOException {
    elastic.index(i -> i.index(properties.alias()).requireAlias(true).id(tenant + ":" + document.productId())
        .versionType(VersionType.ExternalGte).version(version).document(document));
  }

  private void createIndex() throws IOException {
    String name = properties.alias() + "-v1";
    try (InputStream mapping = new ClassPathResource(MAPPING).getInputStream()) {
      elastic.indices().create(c -> c.index(name).withJson(mapping));
    } catch (ElasticsearchException e) {
      if (!"resource_already_exists_exception".equals(e.error().type())) {
        throw e;
      }
    }
    elastic.indices().putAlias(a -> a.index(name).name(properties.alias()).isWriteIndex(true));
  }

  @Override
  public Hits search(String text, Long categoryId, int offset, int limit) {
    try {
      var response = elastic.search(request(text, categoryId, offset, limit), ProductDocument.class);
      var ids = response.hits().hits().stream().map(h -> h.source()).filter(Objects::nonNull)
          .map(ProductDocument::productId).toList();
      var total = response.hits().total();
      return new Hits(ids, total == null ? ids.size() : total.value());
    } catch (IOException | ElasticsearchException e) {
      throw new SearchUnavailableException(e);
    }
  }

  private SearchRequest request(String text, Long categoryId, int offset, int limit) {
    String tenant = TenantContext.require().toString();
    return SearchRequest.of(s -> s
        .index(properties.alias())
        .ignoreUnavailable(true) // no product indexed yet: an empty result, not an error
        .allowNoIndices(true)
        .query(q -> q.bool(b -> {
          b.filter(f -> f.term(t -> t.field("tenantId").value(tenant)));
          b.filter(f -> f.term(t -> t.field("active").value(true)));
          if (categoryId != null) {
            b.filter(f -> f.term(t -> t.field("categoryId").value(categoryId)));
          }
          return text.isBlank() ? b : b.must(matching(text));
        }))
        .sort(o -> o.score(score -> score))
        .sort(o -> o.field(f -> f.field("productId").order(co.elastic.clients.elasticsearch._types.SortOrder.Desc)))
        .from(offset).size(limit));
  }

  /** Whole words with small typos, or the beginning of a name while the customer is still typing. */
  private static Query matching(String text) {
    return BoolQuery.of(b -> b.minimumShouldMatch("1")
        .should(s -> s.multiMatch(m -> m.query(text)
            .fields("name^3", "categoryName^2", "description").fuzziness("AUTO").minimumShouldMatch("2<75%")))
        .should(s -> s.multiMatch(m -> m.query(text).type(TextQueryType.BoolPrefix)
            .fields("name.suggest", "name.suggest._2gram", "name.suggest._3gram")
            .operator(co.elastic.clients.elasticsearch._types.query_dsl.Operator.And))))._toQuery();
  }
}
