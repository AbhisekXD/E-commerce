# Design direction

**What it is.** One storefront engine used by many small Indian shops, plus the desk each shop is run from.
Three people use it: a buyer on a mid-range phone, a shop owner who opens the seller desk between customers,
and the platform team that opens and closes shops.

**Point of view: the photograph is the design.** A shop sells with its photos, so the page gets out of their way:
white ground, plain type, one colour for the action. Every layout is judged with real photographs in it, taken by
different people in different light, because that is what sellers upload.

## Tokens (`app/globals.css`)

| Token | Value | Job |
| --- | --- | --- |
| `--brand` | `#1F4A3B` bottle green | the main action, chosen payment, chart. A shop may replace it through `settings.theme.primaryColor`; used only when white text on it reaches 4.5:1 |
| `--ink`, `--muted` | `#1B1B19`, `#5E5E59` | text, secondary text |
| `--plate`, `--canvas` | `#F3F3F0`, `#F7F7F5` | behind a photo while it loads and in search; ground of the desks and of summaries |
| `--line`, `--field` | `#E2E2DD`, `#83837D` | separators, borders of form controls |
| `--danger`, `--ok`, `--warn` | red, green, brown | states, always with words. The discount is also set in red |

**Type.** Anek Latin (Ek Type, OFL, self-hosted) at its normal width, 400 to 600. It carries a properly drawn ₹.
Headings are small for their importance; only the shop's name is large. Prices and tables use tabular figures.

**Shape and depth.** Corners 4 px, panels 8 px. Shadows only on layers that float.

**Layout.**
- Home: one large photograph, the shop's name beside it with a second product, then categories, then full rows of new products. A category shows another colour of its product when there is one, so photos do not repeat.
- Lists: title and count on the left, sorting on the right, four photos in a row. The header holds the categories, so there is no filter rail.
- Product: photo on the left, everything needed to decide in one column on the right. The square crop has a button for the whole photo. On a phone the buy button follows when it scrolls away.
- Account: orders, wishlist and notifications under one row of tabs. Cart and checkout keep the total beside the work.
- Desks: white side rail, white panels on grey, the day's figures first, then the work waiting.

**Motion.** 160 ms on state changes, 220 ms for sheets, photos zoom 3% inside their frame on hover. All of it is off under
`prefers-reduced-motion`. Nothing moves because the page scrolls.

**Light only.** Shoppers judge product colour on these pages, so there is one ground.

**Words.** Plain sentences, no slogans invented for a shop. A shop's tagline appears only when the shop has set one.
Errors say what happened and what to do next. A button and its confirmation use the same verb.

**Rejected on purpose.** Drawn products, coloured blocks behind products, uppercase micro-labels, gradients, icon-card rows,
numbered "how it works" steps, invented ratings, countdowns, testimonials, statistics nobody measured.
