import fs from "fs";
import { createRequire } from "module";
const require = createRequire(import.meta.url);
const { chromium } = require("/home/user/.cache/pw/node_modules/playwright");

const logoSvg = `
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="100%" height="100%">
  <defs>
    <radialGradient id="bgGlow" cx="54" cy="62" r="68" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#1E1532"/>
      <stop offset="58%" stop-color="#0C0915"/>
      <stop offset="100%" stop-color="#000000"/>
    </radialGradient>
    <radialGradient id="forgeGlow" cx="54" cy="58" r="24" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#FF8E42" stop-opacity="0.67"/>
      <stop offset="58%" stop-color="#D0BCFF" stop-opacity="0.27"/>
      <stop offset="100%" stop-color="#000000" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="guardGrad" x1="34" y1="47" x2="74" y2="53.5" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#D9C8FF"/><stop offset="100%" stop-color="#9C82E8"/>
    </linearGradient>
    <linearGradient id="anvilTop" x1="22" y1="58" x2="82" y2="70" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#F0EAFF"/><stop offset="52%" stop-color="#C4B0FA"/><stop offset="100%" stop-color="#826CC9"/>
    </linearGradient>
    <linearGradient id="anvilFoot" x1="32" y1="78" x2="79" y2="86" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="#BDA9F6"/><stop offset="100%" stop-color="#745FB8"/>
    </linearGradient>
  </defs>
  <rect width="108" height="108" fill="url(#bgGlow)"/>
  <path d="M54,14 L86,32 L86,76 L54,94 L22,76 L22,32 Z" fill="none" stroke="#D0BCFF" stroke-opacity="0.18" stroke-width="1.5"/>
  <ellipse cx="54" cy="60" rx="26" ry="15" fill="url(#forgeGlow)"/>
  <path d="M54,15 L59,20.5 L54,25.5 L49,20.5 Z" fill="#7DD8C8"/>
  <path d="M51.2,24.5 L56.8,24.5 L56.5,32.5 L51.5,32.5 Z" fill="#7E69C4"/>
  <path d="M34,31 L74,31 L69,37.5 L39,37.5 Z" fill="url(#guardGrad)"/>
  <path d="M47,37.5 L54,37.5 L54,60 L48.8,60 Z" fill="#F8F5FF"/>
  <path d="M54,37.5 L61,37.5 L59.2,60 L54,60 Z" fill="#B49CF6"/>
  <path d="M52.5,41 L55.5,41 L55.2,60 L52.8,60 Z" fill="#FF9E4A"/>
  <path d="M19,60.5 C26,60.5 33,59 40,59 L81,59 L86,64.5 L77,71 L38,71 C29.5,71 23,66.5 19,60.5 Z" fill="url(#anvilTop)"/>
  <path d="M43,59 L65,59 L62,62.8 L46,62.8 Z" fill="#FF9740"/>
  <path d="M40,71 L70,71 L67,82 L43,82 Z" fill="#594696"/>
  <path d="M32,82 L78,82 L81,89 L29,89 Z" fill="url(#anvilFoot)"/>
  <path d="M53.3,72.2 L56.7,72.2 L56.7,74.8 L59.3,74.8 L59.3,78.2 L56.7,78.2 L56.7,80.8 L53.3,80.8 L53.3,78.2 L50.7,78.2 L50.7,74.8 L53.3,74.8 Z" fill="#7DD8C8"/>
  <path d="M34,47 L37.8,50.8 L34,54.6 L30.2,50.8 Z" fill="#FFB26B"/>
  <path d="M74,47 L77.8,50.8 L74,54.6 L70.2,50.8 Z" fill="#FFB26B"/>
</svg>`;

const html = `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8"/>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; font-family: -apple-system, Roboto, sans-serif; }
  body { background: #07070A; color: #EAE7F2; padding: 28px; display: flex; gap: 28px; align-items: flex-start; }
  .card { background: #0D0D13; border: 1px solid #1E1E28; border-radius: 20px; padding: 22px; }
  h2 { font-size: 13px; letter-spacing: 0.9px; text-transform: uppercase; color: #D0BCFF; margin-bottom: 16px; font-weight: 600; }
  .logo-grid { display: flex; align-items: flex-end; gap: 20px; margin-bottom: 18px; }
  .logo-box { display: flex; flex-direction: column; align-items: center; gap: 8px; }
  .logo-frame { overflow: hidden; border: 1px solid #262634; background: #000; }
  .caption { font-size: 11px; color: #9A98A6; }
  .phone { width: 390px; height: 780px; background: #000000; border: 1.5px solid #252532; border-radius: 34px; overflow: hidden; display: flex; flex-direction: column; }
  .topbar { height: 52px; padding: 0 16px; display: flex; align-items: center; justify-content: space-between; }
  .brand { display: flex; align-items: center; gap: 9px; font-size: 19px; font-weight: 600; color: #F2EFFA; }
  .actions { display: flex; align-items: center; gap: 4px; }
  .act-btn { width: 36px; height: 36px; border-radius: 18px; display: flex; align-items: center; justify-content: center; color: #A6A3B4; font-size: 18px; }
  .act-btn.add { color: #D0BCFF; font-size: 22px; font-weight: 500; }
  .grid4 { flex: 1; padding: 12px 14px; display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px 12px; align-content: start; }
  .gitem { display: flex; flex-direction: column; align-items: center; gap: 6px; }
  .gicon { width: 100%; aspect-ratio: 1; border-radius: 14px; display: flex; align-items: center; justify-content: center; font-size: 28px; overflow: hidden; }
  .gicon.empty { background: #0D0D13; border: 0.75px solid #1E1E28; }
  .gtitle { font-size: 10.5px; line-height: 13.5px; color: rgba(234,231,242,0.92); text-align: center; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
  .nav { height: 62px; background: #050507; border-top: 1px solid #1B1B24; display: flex; align-items: center; justify-content: space-around; }
  .ntab { display: flex; flex-direction: column; align-items: center; gap: 3px; font-size: 11px; color: #8A8798; }
  .ntab.active { color: #D0BCFF; }
  .pill { width: 52px; height: 26px; border-radius: 13px; background: #2D2347; display: flex; align-items: center; justify-content: center; font-size: 14px; color: #EADDFF; }
  .compat-box { width: 340px; background: #0B0B10; border: 1px solid #242430; border-radius: 20px; padding: 16px; display: flex; flex-direction: column; gap: 10px; }
  .crow { background: #12121A; border: 1px solid #1E1E29; border-radius: 13px; padding: 11px 12px; display: flex; justify-content: space-between; align-items: center; gap: 10px; }
  .ct { font-size: 13px; font-weight: 500; color: #F0ECF8; }
  .cs { font-size: 11px; color: #9693A4; margin-top: 2px; }
  .sw { width: 38px; height: 22px; border-radius: 11px; background: #D0BCFF; position: relative; flex-shrink: 0; }
  .sw::after { content: ""; position: absolute; right: 3px; top: 3px; width: 16px; height: 16px; border-radius: 50%; background: #22143D; }
  .sw.off { background: #2A2935; }
  .sw.off::after { right: auto; left: 3px; background: #8A8798; }
</style>
</head>
<body>
  <div style="display:flex;flex-direction:column;gap:22px;">
    <div class="card">
      <h2>1. Brand Identity — Bold RPG + Forge Emblem (Multi-Scale Readability)</h2>
      <div class="logo-grid">
        <div class="logo-box"><div class="logo-frame" style="width:168px;height:168px;border-radius:38px;">${logoSvg}</div><span class="caption">168px Adaptive Squircle</span></div>
        <div class="logo-box"><div class="logo-frame" style="width:96px;height:96px;border-radius:48px;">${logoSvg}</div><span class="caption">96px Circle</span></div>
        <div class="logo-box"><div class="logo-frame" style="width:48px;height:48px;border-radius:12px;">${logoSvg}</div><span class="caption">48dp Launcher</span></div>
        <div class="logo-box"><div class="logo-frame" style="width:28px;height:28px;border-radius:7px;">${logoSvg}</div><span class="caption">28dp TopBar</span></div>
      </div>
      <div style="font-size:12px;color:#A6A3B4;line-height:1.6;">
        Thick high-contrast RPG Broadsword forged straight into a metallic Anvil with a glowing teal D-Pad carved into the anvil core.<br/>
        Verified sharp silhouette down to 28dp without muddy fine particles.
      </div>
    </div>

    <div class="card">
      <h2>3. In-Game Per-Game Compatibility Submenu (M3 Pure AMOLED)</h2>
      <div class="compat-box">
        <div style="font-size:14px;font-weight:600;color:#F2EFFA;">Compatibility (This Game)</div>
        <div class="crow"><div><div class="ct">NW.js Desktop Shim</div><div class="cs">ON · PC fs/Buffer/nw.gui emulation</div></div><div class="sw"></div></div>
        <div class="crow"><div><div class="ct">Plugin Error Guard</div><div class="cs">Shield non-fatal plugin TypeErrors (40/4s breaker)</div></div><div class="sw"></div></div>
        <div class="crow"><div><div class="ct">Missing Asset Guard</div><div class="cs">1x1 transparent PNG / silent audio on 404</div></div><div class="sw"></div></div>
        <div class="crow"><div><div class="ct">Force Canvas 2D Mode</div><div class="cs">Turn ON if WebGL causes black screen or GPU glitches</div></div><div class="sw off"></div></div>
      </div>
    </div>
  </div>

  <div class="card">
    <h2>2. Redesigned Calm 4-Col Minimal Library (Pure #000000 AMOLED · M3)</h2>
    <div class="phone">
      <div class="topbar">
        <div class="brand">
          <div style="width:28px;height:28px;border-radius:7px;overflow:hidden;">${logoSvg}</div>
          <span>RPGForge</span>
        </div>
        <div class="actions">
          <div class="act-btn add">+</div>
          <div class="act-btn">&#x1F50D;</div>
          <div class="act-btn">&#x2261;</div>
          <div class="act-btn">&#x25A6;</div>
        </div>
      </div>
      <div class="grid4">
        <div class="gitem"><div class="gicon" style="background:linear-gradient(135deg,#2a68f2,#7fc4ff);color:#fff;font-weight:700;">&#9876;</div><div class="gtitle">Blessing of the Elven</div></div>
        <div class="gitem"><div class="gicon" style="background:linear-gradient(135deg,#992020,#e5493a);color:#fff;">&#x1F34E;</div><div class="gtitle">Daily Lives of My Cousin</div></div>
        <div class="gitem"><div class="gicon" style="background:linear-gradient(135deg,#f6c86e,#201815);color:#000;">&#x1F408;</div><div class="gtitle">Forbidden Warmth</div></div>
        <div class="gitem"><div class="gicon" style="background:linear-gradient(135deg,#2d7a47,#72c962);color:#fff;">&#x1F3DD;</div><div class="gtitle">Let's Go! My Harem Farm</div></div>
        <div class="gitem"><div class="gicon" style="background:linear-gradient(135deg,#c96ea8,#56347a);color:#fff;">&#x1F9DA;</div><div class="gtitle">Example Game</div></div>
        <div class="gitem"><div class="gicon empty"></div><div class="gtitle">Untitled MV Project</div></div>
      </div>
      <div class="nav">
        <div class="ntab active"><div class="pill">&#x25A6;</div><span>Library</span></div>
        <div class="ntab"><span style="font-size:15px;">&#x2699;</span><span>Engines</span></div>
        <div class="ntab"><span style="font-size:15px;">&#x2630;</span><span>Settings</span></div>
      </div>
    </div>
  </div>
</body>
</html>`;

(async () => {
  const browser = await chromium.launch({ headless: true });
  const page = await browser.newPage({ viewport: { width: 1060, height: 920 } });
  await page.setContent(html);
  fs.mkdirSync("/home/user/screenshots", { recursive: true });
  await page.screenshot({ path: "/home/user/screenshots/rpgforge_v2_art_audit.png", fullPage: true });
  await browser.close();
  console.log("Rendered /home/user/screenshots/rpgforge_v2_art_audit.png");
})();
