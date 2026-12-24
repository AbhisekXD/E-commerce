// Fills the two local demo shops through the seller API: categories, products, stock and photographs.
// Usage (API, Keycloak and MinIO running): TEST_USER_PASSWORD=... node --env-file=.env scripts/seed-demo.mjs
// Products that already exist are left alone, so it can be run again. Add --fresh to delete the demo products and make them anew.
// The photographs are in scripts/demo-photos, with their sources in CREDITS.md there.
import { readFile } from 'node:fs/promises';
import path from 'node:path';

const photos = path.join(import.meta.dirname, 'demo-photos');
const keycloak = process.env.KEYCLOAK_URL ?? 'http://localhost:8180';
const port = process.env.API_PORT ?? '8080';
const password = process.env.TEST_USER_PASSWORD;
const internalToken = process.env.INTERNAL_API_TOKEN;
if (!password || !internalToken) throw new Error('Set TEST_USER_PASSWORD and INTERNAL_API_TOKEN');
// Node cannot resolve *.localhost on Windows, so the shop is named by header, as the web server does.
const api = `http://localhost:${port}/api`;
const fresh = process.argv.includes('--fresh');

/** Each colour has its swatch and its photographs, the best one first. */
const shops = [
  { host: 'shop-a', user: 'admin-a@shop.test', categories: ['Clothing', 'Kitchen', 'Home'], products: [
    { name: 'Handloom Cotton Kurta', category: 'Clothing', price: 1299, mrp: 1699, stock: 14,
      colours: { Mint: ['#B5D0B8', 'kurta-green', 'loom'], Black: ['#1E1E20', 'kurta-black'] }, sizes: ['S', 'M', 'L', 'XL'],
      description: 'Straight-cut kurta woven on a handloom from soft 60-count cotton, with side slits and a short button placket. Small slubs in the yarn are part of the weave.',
      attributes: { Fabric: '100% cotton, handloom', Fit: 'Regular, knee length', Care: 'Cold hand wash, dry in shade' } },
    { name: 'Everyday Crew T-Shirt', category: 'Clothing', price: 499, mrp: 699, stock: 40,
      colours: { White: ['#F4F4F2', 'tshirt-white'], Black: ['#1E1E20', 'tshirt-black'] }, sizes: ['S', 'M', 'L'],
      description: 'Mid-weight combed cotton T-shirt with a ribbed neck that keeps its shape. Pre-washed, so it stays the size you buy.',
      attributes: { Fabric: '180 GSM combed cotton', Fit: 'Regular', Care: 'Machine wash cold' } },
    { name: 'Canvas Market Tote', category: 'Clothing', price: 349, stock: 60,
      colours: { Natural: ['#E4DCCB', 'tote-natural', 'tote-natural-detail'], Black: ['#1E1E20', 'tote-black'] },
      description: 'Heavy canvas bag for the weekly vegetable run. Carries about 12 kg and folds flat.',
      attributes: { Material: '14 oz cotton canvas', Size: '38 × 40 cm' } },
    { name: 'Steel Water Bottle', category: 'Kitchen', price: 749, mrp: 899, stock: 25,
      colours: { Green: ['#4F7358', 'bottle-green'], White: ['#F4F4F2', 'bottle-white'] }, option: { name: 'Capacity', values: { '750 ml': 0, '1 litre': 150 } },
      description: 'Double-walled bottle that keeps water cold through a workday. The matt coating does not slip in a wet hand.',
      attributes: { Material: '304 stainless steel', Insulation: 'Cold 18 h, hot 10 h', Lid: 'Leak-proof, BPA free' } },
    { name: 'Stoneware Chai Mug', category: 'Kitchen', price: 299, stock: 4,
      colours: { 'Blue grey': ['#A9B8BD', 'mug-blue-grey'], Cream: ['#EDE6D8', 'mug-cream', 'mug-cream-above'] },
      description: 'Hand-thrown stoneware mug for a proper cup of chai. Glaze and shape vary a little from piece to piece.',
      attributes: { Capacity: '260 ml', Care: 'Dishwasher and microwave safe' } },
    { name: 'Block Print Cushion Cover', category: 'Home', price: 449, mrp: 599, stock: 18,
      colours: { Indigo: ['#2B2F6B', 'cushion-indigo', 'cushion-stack'], Marigold: ['#E39A3B', 'cushion-marigold'] },
      description: 'Cotton cover printed by hand with carved wooden blocks. Hidden zip. Cushion not included.',
      attributes: { Fabric: 'Cotton', Size: '40 × 40 cm', Care: 'Wash separately the first time' } },
    { name: 'Brass Table Diya', category: 'Home', price: 1899, stock: 0, colours: { Brass: ['#C39A3B', 'diya-brass'] },
      description: 'Cast brass oil lamp for the puja room or a dining table. Develops a warm patina; polish with tamarind to bring back the shine.',
      attributes: { Material: 'Cast brass', Width: '11 cm', Weight: '620 g' } },
  ] },
  { host: 'shop-b', user: 'admin-b@shop.test', categories: ['Writing', 'Desk'], products: [
    { name: 'Ruled Notebook A5', category: 'Writing', price: 249, stock: 80,
      colours: { Blue: ['#1F63D6', 'notebook-blue'], White: ['#F4F4F2', 'notebook-white'] }, description: 'Thread-bound notebook that lies flat, with 160 ruled pages of paper that takes ink without bleeding.',
      attributes: { Paper: '90 GSM, ruled 7 mm', Pages: '160' } },
    { name: 'Fountain Pen', category: 'Writing', price: 899, mrp: 1099, stock: 12,
      colours: { Black: ['#1E1E20', 'pen-black'], Gold: ['#B98F62', 'pen-gold'] }, description: 'Pen with a two-tone steel nib. Comes with a converter for bottled ink and one blue cartridge.',
      attributes: { Nib: 'Fine, steel', Filling: 'Cartridge or converter' } },
    { name: 'Desk Organiser', category: 'Desk', price: 1150, stock: 9,
      colours: { Sheesham: ['#8A5A3C', 'organiser-wood'] }, description: 'Two open boxes for pens, clips and notes, made from solid sheesham wood with a food-safe oil finish.',
      attributes: { Material: 'Sheesham wood', Size: '10 × 10 × 10 cm each' } },
  ] },
];

async function json(url, options = {}) {
  const res = await fetch(url, options);
  const body = await res.json().catch(() => ({}));
  if (!res.ok && res.status !== 409) throw new Error(`${options.method ?? 'GET'} ${url}: ${res.status} ${JSON.stringify(body)}`);
  return { status: res.status, data: body.data ?? body };
}

const slugOf = text => text.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

function body(p, categoryId) {
  const second = p.sizes ? { name: 'Size', values: Object.fromEntries(p.sizes.map(s => [s, 0])) } : p.option;
  const variants = Object.keys(p.colours).flatMap(colour => Object.entries(second?.values ?? { '': 0 }).map(([value, extra]) => ({
    sku: [slugOf(p.name), slugOf(colour), slugOf(value)].filter(Boolean).join('-').toUpperCase(),
    price: p.price + extra, ...(p.mrp ? { mrp: p.mrp + extra } : {}), initialStock: p.stock,
    values: { Colour: colour, ...(value ? { [second.name]: value } : {}) },
  })));
  return {
    name: p.name, slug: slugOf(p.name), categoryId, description: p.description, attributes: p.attributes, variants,
    options: [{ name: 'Colour', values: Object.entries(p.colours).map(([value, [swatch]]) => ({ value, swatch })) },
      ...(second ? [{ name: second.name, values: Object.keys(second.values).map(value => ({ value })) }] : [])],
  };
}

async function seed(shop) {
  const { data: login } = await json(`${keycloak}/realms/shop/protocol/openid-connect/token`, { method: 'POST',
    body: new URLSearchParams({ grant_type: 'password', client_id: 'shop-cli', scope: 'openid', username: shop.user, password }) });
  const { data: tenant } = await json(`${api}/internal/shops?host=${shop.host}.localhost`, { headers: { 'X-Internal-Token': internalToken } });
  const shopHeaders = { 'X-Internal-Token': internalToken, 'X-Tenant-Id': tenant.id };
  const headers = { ...shopHeaders, Authorization: `Bearer ${login.access_token}`, 'Content-Type': 'application/json' };
  const send = (url, data) => json(api + url, { method: 'POST', headers, body: JSON.stringify(data) });

  for (const name of shop.categories) await send('/admin/categories', { name });
  const ids = Object.fromEntries((await json(`${api}/categories`, { headers: shopHeaders })).data.map(c => [c.name, c.id]));

  for (const p of [...shop.products].reverse()) { // newest first in the shop
    const old = (await json(`${api}/admin/products?q=${encodeURIComponent(p.name)}`, { headers })).data.items.find(i => i.slug === slugOf(p.name));
    if (old && !fresh) {
      console.log(`${shop.host}: ${p.name} is already there`);
      continue;
    }
    if (old) await json(`${api}/admin/products/${old.id}`, { method: 'DELETE', headers });
    const created = await send('/admin/products', body(p, ids[p.category]));
    if (created.status === 409) throw new Error(`${p.name}: ${JSON.stringify(created.data)}`);
    const product = created.data;
    const colours = product.options.find(o => o.name === 'Colour').values;
    let count = 0;
    for (const value of colours) {
      for (const name of p.colours[value.value].slice(1)) {
        const jpeg = await readFile(path.join(photos, `${name}.jpg`));
        const { data: ticket } = await send('/admin/media/upload-url',
          { productId: product.id, fileName: `${name}.jpg`, contentType: 'image/jpeg', size: jpeg.length });
        const put = await fetch(ticket.url, { method: 'PUT', headers: ticket.headers, body: jpeg });
        if (!put.ok) throw new Error(`Upload failed: ${put.status} ${await put.text()}`);
        await send('/admin/media/confirm', { productId: product.id, key: ticket.key, optionValueId: value.id });
        count++;
      }
    }
    console.log(`${shop.host}: ${p.name}, ${product.variants.length} variants, ${count} photographs`);
  }
}

for (const shop of shops) await seed(shop);
