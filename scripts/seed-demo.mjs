// Fills the two local demo shops through the seller API: categories, products, stock and drawn pictures.
// Usage (API, Keycloak and MinIO running): TEST_USER_PASSWORD=... node --env-file=.env scripts/seed-demo.mjs
// Products that already exist are left alone, so it can be run again. Add --pictures to draw their pictures anew.
import { createRequire } from 'node:module';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const sharp = createRequire(path.resolve(process.env.WEB_DIR ?? path.join(root, 'web'), 'package.json'))('sharp');
const keycloak = process.env.KEYCLOAK_URL ?? 'http://localhost:8180';
const port = process.env.API_PORT ?? '8080';
const password = process.env.TEST_USER_PASSWORD;
const internalToken = process.env.INTERNAL_API_TOKEN;
if (!password || !internalToken) throw new Error('Set TEST_USER_PASSWORD and INTERNAL_API_TOKEN');
// Node cannot resolve *.localhost on Windows, so the shop is named by header, as the web server does.
const api = `http://localhost:${port}/api`;

const INK = '#14262A';
/** Mixes a colour with black or white, for folds and shadows. */
const mix = (hex, other, part) => '#' + [1, 3, 5].map(i => Math.round(
  parseInt(hex.slice(i, i + 2), 16) * (1 - part) + parseInt(other.slice(i, i + 2), 16) * part)
  .toString(16).padStart(2, '0')).join('');
const dark = (c, p = 0.18) => mix(c, '#000000', p);
const light = (c, p = 0.3) => mix(c, '#ffffff', p);

const draw = {
  tshirt: c => `<path d="M420 250 L300 310 L200 500 L310 560 L350 490 L350 960 L850 960 L850 490 L890 560 L1000 500 L900 310 L780 250 C740 330 460 330 420 250Z" fill="${c}"/>
    <path d="M420 250 C460 330 740 330 780 250 L750 240 C710 295 490 295 450 240Z" fill="${dark(c)}"/>
    <path d="M350 490 L365 420 M850 490 L835 420" stroke="${dark(c)}" stroke-width="6" fill="none"/>`,
  kurta: c => `<path d="M440 160 L330 210 L210 560 L310 600 L375 430 L335 1060 Q600 1085 865 1060 L825 430 L890 600 L990 560 L870 210 L760 160 C720 215 480 215 440 160Z" fill="${c}"/>
    <path d="M575 200 H625 V520 H575Z" fill="${dark(c, 0.12)}"/>
    ${[260, 330, 400, 470].map(y => `<circle cx="600" cy="${y}" r="9" fill="${light(c, 0.7)}"/>`).join('')}
    <path d="M440 160 C480 215 720 215 760 160 L745 140 C700 180 500 180 455 140Z" fill="${dark(c)}"/>
    <path d="M338 1022 Q600 1046 862 1022" stroke="${light(c, 0.6)}" stroke-width="10" fill="none"/>
    <path d="M392 860 L384 1062 M808 860 L816 1062" stroke="${dark(c, 0.3)}" stroke-width="7"/>`,
  bottle: c => `<rect x="520" y="150" width="160" height="110" rx="14" fill="${INK}"/><rect x="540" y="260" width="120" height="50" fill="#B9C4C6"/>
    <path d="M540 300 H660 C720 330 750 370 750 430 V1000 Q750 1050 700 1050 H500 Q450 1050 450 1000 V430 C450 370 480 330 540 300Z" fill="${c}"/>
    <rect x="490" y="440" width="34" height="520" rx="17" fill="${light(c, 0.4)}"/><rect x="450" y="1000" width="300" height="50" rx="20" fill="${dark(c)}"/>`,
  mug: c => `<path d="M780 480 H850 A130 130 0 0 1 850 760 H780" fill="none" stroke="${dark(c, 0.1)}" stroke-width="52"/>
    <path d="M330 380 H800 V800 Q800 900 700 900 H430 Q330 900 330 800Z" fill="${c}"/><ellipse cx="565" cy="380" rx="235" ry="50" fill="${dark(c)}"/>
    <ellipse cx="565" cy="390" rx="205" ry="36" fill="#5B3A29"/><path d="M330 700 H800 V800 Q800 900 700 900 H430 Q330 900 330 800Z" fill="${dark(c, 0.1)}"/>`,
  tote: c => `<path d="M440 480 C440 170 760 170 760 480" fill="none" stroke="${dark(c)}" stroke-width="34"/>
    <path d="M310 440 H890 L930 1010 H270Z" fill="${c}"/><path d="M310 440 H890 L894 490 H306Z" fill="${dark(c, 0.1)}"/>
    <path d="M480 760 q60 -120 120 0 q60 -120 120 0 q-60 120 -120 0 q-60 120 -120 0" fill="none" stroke="${dark(c, 0.45)}" stroke-width="12"/>`,
  cushion: c => `<path d="M270 290 Q600 350 930 290 Q870 600 930 910 Q600 850 270 910 Q330 600 270 290Z" fill="${c}"/>
    ${[0, 1, 2].flatMap(r => [0, 1, 2].map(k => `<path d="M${430 + k * 170} ${400 + r * 180} l45 45 l-45 45 l-45 -45z" fill="${(r + k) % 2 ? light(c, 0.55) : dark(c)}"/>`)).join('')}`,
  notebook: c => `<path d="M360 230 H850 V990 H360Z" fill="#F7F4EC"/><path d="M340 210 H830 Q850 210 850 230 V950 Q850 970 830 970 H340Z" fill="${c}"/>
    <rect x="340" y="210" width="70" height="760" fill="${dark(c)}"/><rect x="490" y="340" width="270" height="130" fill="#F7F4EC"/>
    <path d="M520 390 H730 M520 425 H660" stroke="${INK}" stroke-width="8"/><path d="M780 970 V1060 L800 1035 L820 1060 V970Z" fill="#F6B93B"/>`,
  lamp: c => `<path d="M600 190 C660 280 650 340 600 350 C550 340 540 280 600 190Z" fill="#F6B93B"/><path d="M600 250 C625 295 622 330 600 335 C578 330 575 295 600 250Z" fill="#E4572E"/>
    <path d="M400 370 H800 Q790 470 640 480 V800 H560 V480 Q410 470 400 370Z" fill="${c}"/><path d="M560 560 H640 M550 640 H650 M560 720 H640" stroke="${dark(c, 0.3)}" stroke-width="22"/>
    <path d="M560 800 H640 L780 940 H420Z" fill="${dark(c, 0.1)}"/><rect x="390" y="940" width="420" height="60" rx="16" fill="${dark(c)}"/>`,
  pen: c => `<g transform="rotate(38 600 600)"><rect x="555" y="250" width="90" height="560" rx="14" fill="${c}"/><rect x="555" y="250" width="90" height="250" rx="14" fill="${dark(c)}"/>
    <rect x="626" y="290" width="16" height="190" rx="8" fill="#F6B93B"/><path d="M565 810 H635 L606 950 H594Z" fill="#B9C4C6"/><path d="M600 860 V950" stroke="${INK}" stroke-width="5"/></g>`,
  organiser: c => `<path d="M340 420 L860 420 L910 900 H290Z" fill="${dark(c)}"/><path d="M400 260 V560 M470 220 V560 M540 280 V560" stroke="#0B5C63" stroke-width="30"/>
    <path d="M650 300 H790 V560 H650Z" fill="#F7F4EC"/><path d="M310 560 H890 L910 900 H290Z" fill="${c}"/><path d="M595 560 V900" stroke="${dark(c)}" stroke-width="10"/>`,
};
/** Transparent, because the web app puts its own colour behind every product. */
const picture = (kind, colour) => sharp(Buffer.from(
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1200 1200" width="1600" height="1600">${draw[kind](colour)}</svg>`))
  .png({ compressionLevel: 9 }).toBuffer();

const shops = [
  { host: 'shop-a', user: 'admin-a@shop.test', categories: ['Clothing', 'Kitchen', 'Home'], products: [
    { kind: 'kurta', name: 'Handloom Cotton Kurta', category: 'Clothing', price: 1299, mrp: 1699, stock: 14,
      colours: { Indigo: '#33477A', Madder: '#A33B2E' }, sizes: ['S', 'M', 'L', 'XL'],
      description: 'Straight-cut kurta woven on a handloom from soft 60-count cotton. Side slits and wooden buttons. Small slubs in the yarn are part of the weave.',
      attributes: { Fabric: '100% cotton, handloom', Fit: 'Regular, knee length', Care: 'Cold hand wash, dry in shade' } },
    { kind: 'tshirt', name: 'Everyday Crew T-Shirt', category: 'Clothing', price: 499, mrp: 699, stock: 40,
      colours: { Charcoal: '#3A4246', Marigold: '#E9A82B', Peacock: '#0F6E75' }, sizes: ['S', 'M', 'L'],
      description: 'Mid-weight combed cotton T-shirt with a ribbed neck that keeps its shape. Pre-washed, so it stays the size you buy.',
      attributes: { Fabric: '180 GSM combed cotton', Fit: 'Regular', Care: 'Machine wash cold' } },
    { kind: 'tote', name: 'Canvas Market Tote', category: 'Clothing', price: 349, stock: 60,
      colours: { Natural: '#D9C7A3', Olive: '#6B7445' },
      description: 'Heavy canvas bag for the weekly vegetable run. Carries about 12 kg and folds flat.',
      attributes: { Material: '14 oz cotton canvas', Size: '38 × 40 × 10 cm' } },
    { kind: 'bottle', name: 'Steel Water Bottle', category: 'Kitchen', price: 749, mrp: 899, stock: 25,
      colours: { Sage: '#7E9B84', Slate: '#55656E' }, option: { name: 'Capacity', values: { '750 ml': 0, '1 litre': 150 } },
      description: 'Double-walled bottle that keeps water cold through a workday. Wide mouth for ice and easy cleaning.',
      attributes: { Material: '304 stainless steel', Insulation: 'Cold 18 h, hot 10 h', Lid: 'Leak-proof, BPA free' } },
    { kind: 'mug', name: 'Stoneware Chai Mug', category: 'Kitchen', price: 299, stock: 4,
      colours: { Sand: '#D8B98A', 'Deep blue': '#2B4C7E' },
      description: 'Hand-thrown stoneware mug for a proper cup of chai. Glaze and shape vary a little from piece to piece.',
      attributes: { Capacity: '260 ml', Care: 'Dishwasher and microwave safe' } },
    { kind: 'cushion', name: 'Block Print Cushion Cover', category: 'Home', price: 449, mrp: 599, stock: 18,
      colours: { Rust: '#B5523B', Teal: '#1E7F80' },
      description: 'Cotton cover printed by hand with carved wooden blocks. Hidden zip. Cushion not included.',
      attributes: { Fabric: 'Cotton', Size: '40 × 40 cm', Care: 'Wash separately the first time' } },
    { kind: 'lamp', name: 'Brass Table Diya', category: 'Home', price: 1899, stock: 0, colours: { Brass: '#C39A3B' },
      description: 'Cast brass oil lamp for the puja room or a dining table. Develops a warm patina; polish with tamarind to bring back the shine.',
      attributes: { Material: 'Cast brass', Height: '16 cm', Weight: '620 g' } },
  ] },
  { host: 'shop-b', user: 'admin-b@shop.test', categories: ['Writing', 'Desk'], products: [
    { kind: 'notebook', name: 'Ruled Notebook A5', category: 'Writing', price: 249, stock: 80,
      colours: { Brick: '#A8483A', Forest: '#2F5D46' }, description: 'Thread-bound notebook that lies flat, with 160 ruled pages of paper that takes ink without bleeding.',
      attributes: { Paper: '90 GSM, ruled 7 mm', Pages: '160' } },
    { kind: 'pen', name: 'Fountain Pen', category: 'Writing', price: 899, mrp: 1099, stock: 12,
      colours: { Black: '#23282B', Burgundy: '#6E2233' }, description: 'Light resin pen with a steel nib. Comes with a converter for bottled ink and one blue cartridge.',
      attributes: { Nib: 'Fine, steel', Filling: 'Cartridge or converter' } },
    { kind: 'organiser', name: 'Desk Organiser', category: 'Desk', price: 1150, stock: 9,
      colours: { Sheesham: '#8A5A3C' }, description: 'Two-part stand for pens, scissors and notes, made from solid sheesham wood with a food-safe oil finish.',
      attributes: { Material: 'Sheesham wood', Size: '20 × 11 × 12 cm' } },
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
    options: [{ name: 'Colour', values: Object.entries(p.colours).map(([value, swatch]) => ({ value, swatch })) },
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
    const created = await send('/admin/products', body(p, ids[p.category]));
    let product = created.data;
    if (created.status === 409) {
      if (!process.argv.includes('--pictures')) {
        console.log(`${shop.host}: ${p.name} is already there`);
        continue;
      }
      const found = (await json(`${api}/admin/products?q=${encodeURIComponent(p.name)}`, { headers })).data.items.find(i => i.slug === slugOf(p.name));
      product = (await json(`${api}/admin/products/${found.id}`, { headers })).data;
      for (const image of product.images) await json(`${api}/admin/media/${image.id}`, { method: 'DELETE', headers });
    }
    const colours = product.options.find(o => o.name === 'Colour').values;
    for (const value of colours) {
      const png = await picture(p.kind, p.colours[value.value]);
      const { data: ticket } = await send('/admin/media/upload-url',
        { productId: product.id, fileName: `${slugOf(value.value)}.png`, contentType: 'image/png', size: png.length });
      const put = await fetch(ticket.url, { method: 'PUT', headers: ticket.headers, body: png });
      if (!put.ok) throw new Error(`Upload failed: ${put.status} ${await put.text()}`);
      await send('/admin/media/confirm', { productId: product.id, key: ticket.key, optionValueId: value.id });
    }
    console.log(`${shop.host}: ${p.name}, ${product.variants.length} variants, ${colours.length} pictures`);
  }
}

for (const shop of shops) await seed(shop);
