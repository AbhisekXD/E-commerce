# Design direction

**What it is.** One storefront engine used by many small Indian shops, plus the desk each shop is run from.
Three people use it: a buyer on a mid-range phone, a shop owner who opens the seller desk between customers,
and the platform team that opens and closes shops.

**Point of view: the goods bring the colour.** The shell is calm and confident; colour comes from what is sold.
The one memorable move is the *plate*: every product sits on a flat colour field, and on the product page the
plate takes the tint of the colour the buyer picks. Nothing else on a page competes with that.

## Tokens (`app/globals.css`)

| Token | Value | Job |
| --- | --- | --- |
| `--brand` | `#0B5C63` peacock | header, primary action, selection, chart. A shop may replace it through `settings.theme.primaryColor`; used only when white text on it reaches 4.5:1 |
| `--ink` | `#14262A` | text |
| `--muted` | `#50646A` | secondary text (over 5:1 on white and on the plate) |
| `--plate` | `#E6EEED` | product field, quiet grounds |
| `--line` | `#CFDBD9` | separators; form fields use the darker `--field` |
| `--marigold` | `#F6B93B` | offers and low stock only, always with ink text |
| `--danger`, `--ok`, `--warn` | red, green, brown | states, always with an icon or words |

**Type.** Anek Latin (Ek Type, OFL, self-hosted). It has a width axis, so one family does both jobs: headings are
set wide (118%), everything else at normal width. It carries a properly drawn ₹. Prices and tables use tabular figures.

**Shape and depth.** 4 px corners on controls and plates. No shadows except on layers that float (dialogs, toasts).
No cards around things that whitespace can group.

**Layout.** Left-aligned everywhere, 1280 px container, 4 px spacing scale. The home page opens with the newest
product at full size beside the shop's name; categories are a typographic list, not tiles. The seller and platform
desks use a coloured side rail, tables on wide screens and stacked rows on phones.

**Motion.** 160 ms ease-out on state changes, 220 ms for sheets, the plate's colour change is the one authored
moment (320 ms). All of it is off under `prefers-reduced-motion`.

**Light only.** Shoppers judge product colour on these pages, so there is one ground, tuned for daylight on a phone.

**Words.** Plain sentences, no slogans invented for a shop. A shop's tagline appears only when the shop has set one.
Errors say what happened and what to do next. A button and its confirmation use the same verb.

**Rejected on purpose.** Eyebrow labels, uppercase micro-labels, gradient washes, icon-card rows, invented ratings,
countdowns, testimonials, statistics nobody measured.
