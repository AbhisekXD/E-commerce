// Product pictures for the test shop, drawn for this project. No third-party artwork.
import sharp from "sharp";

const shade = (hex, f) => "#" + [1, 3, 5].map((i) => Math.round(Math.min(255, parseInt(hex.slice(i, i + 2), 16) * f)).toString(16).padStart(2, "0")).join("");

const shapes = {
  tshirt: (c, d, l) => `<path d="M215 120 L120 165 L55 300 L140 345 L165 300 L165 640 Q300 660 435 640 L435 300 L460 345 L545 300 L480 165 L385 120 Q300 175 215 120Z" fill="${c}"/>
    <path d="M165 300 L165 640 Q195 645 220 648 Q190 480 165 300Z M435 300 L435 640 Q405 645 380 648 Q412 480 435 300Z" fill="${d}" opacity=".55"/>
    <path d="M215 120 Q300 175 385 120 L372 113 Q300 156 228 113Z" fill="${d}"/><path d="M228 113 Q300 138 372 113 Q300 156 228 113Z" fill="${shade(c, 0.55)}"/>
    <path d="M250 260 Q270 420 245 600 M350 240 Q338 400 362 610" stroke="${l}" stroke-width="5" fill="none" opacity=".5" stroke-linecap="round"/>`,
  kurta: (c, d, l) => `<path d="M225 70 L140 105 L70 390 L135 408 L178 260 L150 690 L278 700 L300 560 L322 700 L450 690 L422 260 L465 408 L530 390 L460 105 L375 70 Q300 110 225 70Z" fill="${c}"/>
    <path d="M178 260 L150 690 L196 694 Q180 480 178 260Z M422 260 L450 690 L404 694 Q420 480 422 260Z" fill="${d}" opacity=".6"/>
    <path d="M225 70 Q300 110 375 70 L362 60 Q300 92 238 60Z" fill="${d}"/><rect x="288" y="92" width="24" height="190" fill="${d}"/>
    ${[120, 165, 210, 255].map((y) => `<circle cx="300" cy="${y}" r="5" fill="${l}"/>`).join("")}
    <path d="M152 655 L281 666 M319 666 L448 655 M74 372 L139 390 M526 372 L461 390" stroke="${l}" stroke-width="6" opacity=".8"/>`,
  stole: (c, d, l) => `<path d="M190 90 Q300 50 410 90 L430 300 Q425 500 445 640 L330 640 Q320 420 300 240 Q280 420 270 640 L155 640 Q175 500 170 300Z" fill="${c}"/>
    <path d="M300 240 Q250 160 190 90 Q180 200 170 300 Q240 260 300 240Z" fill="${d}" opacity=".6"/>
    ${[560, 585, 610].map((y) => `<path d="M158 ${y} H272 M328 ${y} H443" stroke="${l}" stroke-width="8"/>`).join("")}
    ${Array.from({ length: 12 }, (_, i) => `<path d="M${160 + i * 10} 640 v38 M${335 + i * 10} 640 v38" stroke="${d}" stroke-width="4"/>`).join("")}`,
  tote: (c, d, l) => `<path d="M215 270 V170 Q215 90 300 90 Q385 90 385 170 V270" fill="none" stroke="${d}" stroke-width="22"/>
    <path d="M120 250 H480 L500 680 H100Z" fill="${c}"/><path d="M120 250 H480 L482 285 H118Z" fill="${d}" opacity=".7"/>
    <path d="M100 680 L112 420 Q150 560 170 680Z M500 680 L488 420 Q450 560 430 680Z" fill="${d}" opacity=".4"/>
    <g fill="none" stroke="${l}" stroke-width="7"><circle cx="300" cy="480" r="80"/><path d="M300 400 V560 M220 480 H380 M243 423 L357 537 M357 423 L243 537"/></g>`,
  cushion: (c, d, l) => `<path d="M90 190 Q300 215 510 190 Q485 400 510 610 Q300 585 90 610 Q115 400 90 190Z" fill="${c}"/>
    <path d="M510 190 Q485 400 510 610 Q300 585 90 610 Q330 560 430 440 Q480 330 510 190Z" fill="${d}" opacity=".35"/>
    ${[0, 1, 2, 3, 4].map((i) => `<path d="M${165 + i * 66} 235 l28 34 l-28 34 l-28 -34z M${165 + i * 66} 366 l28 34 l-28 34 l-28 -34z M${165 + i * 66} 497 l28 34 l-28 34 l-28 -34z" fill="${l}"/>`).join("")}`,
  runner: (c, d, l) => `<path d="M60 250 L450 150 L545 520 L155 620Z" fill="${c}"/><path d="M155 620 L545 520 L550 548 L162 650Z" fill="${d}"/>
    ${[0.12, 0.2, 0.8, 0.88].map((t) => `<path d="M${60 + 390 * t} ${250 - 100 * t} l95 370" stroke="${l}" stroke-width="9"/>`).join("")}`,
};

export const kinds = Object.keys(shapes);

export function garment(kind, colour, turn = 0) {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 750" width="1200" height="1500">
    <g transform="rotate(${turn} 300 375) translate(300 375) scale(.9) translate(-300 -375)">${shapes[kind](colour, shade(colour, 0.72), shade(colour, 1.45) === "#ffffff" ? "#c9b98f" : shade(colour, 1.45))}</g></svg>`;
  return sharp(Buffer.from(svg)).webp({ quality: 88 }).toBuffer();
}
