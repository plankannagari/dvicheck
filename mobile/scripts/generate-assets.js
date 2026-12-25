// Build-time only (never imported by the app):
//   node scripts/generate-assets.js
//
// Day 41: all app icons come from ONE source image, assets/logo-source.png
// (1024x1024, opaque, artwork inside the middle ~55%). To change the logo,
// replace that file and re-run this script. Until Day 41 this script drew a
// hand-built receipt glyph from SVG instead.
//
//   icon.png          1024 full-bleed, alpha removed (App Store rejects transparency;
//                     iOS applies its own rounded mask)
//   adaptive-icon.png 1024 Android foreground; the source is opaque and its artwork
//                     sits inside the 66% safe zone, so it is used full-bleed
//   splash-icon.png   400 rounded tile on transparent (native splash + SplashScreen.js,
//                     both on the light COLORS.bg background)
//   favicon.png       48 (web only)
const path = require('path');
const sharp = require('sharp');

const ASSETS = path.join(__dirname, '..', 'assets');
const SRC = path.join(ASSETS, 'logo-source.png');
const out = (name) => path.join(ASSETS, name);

async function main() {
  const meta = await sharp(SRC).metadata();
  if (meta.width !== meta.height || meta.width < 1024) {
    throw new Error(`logo-source.png must be square and at least 1024px (got ${meta.width}x${meta.height})`);
  }
  const base = () => sharp(SRC).resize(1024, 1024);

  // Flatten onto the logo's own dark corner colour and drop the alpha channel entirely
  await base().flatten({ background: '#1b1c21' }).removeAlpha().png().toFile(out('icon.png'));
  await base().flatten({ background: '#1b1c21' }).removeAlpha().png().toFile(out('adaptive-icon.png'));

  // Rounded tile (iOS-like corner radius ~22.4%) with transparent corners
  const size = 400;
  const r = Math.round(size * 0.224);
  const mask = Buffer.from(
    `<svg width="${size}" height="${size}"><rect width="${size}" height="${size}" rx="${r}" ry="${r}" fill="#fff"/></svg>`
  );
  await sharp(SRC).resize(size, size).ensureAlpha()
    .composite([{ input: mask, blend: 'dest-in' }])
    .png().toFile(out('splash-icon.png'));

  await base().resize(48, 48).flatten({ background: '#1b1c21' }).removeAlpha().png().toFile(out('favicon.png'));

  console.log('Generated icon.png, adaptive-icon.png, splash-icon.png, favicon.png from logo-source.png');
}

main().catch((e) => { console.error(e.message); process.exit(1); });
