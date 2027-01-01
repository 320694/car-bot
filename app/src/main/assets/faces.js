// 100 extra faces + the old moods, drawn in one glowing style.
// Each code: left eye, right eye, pupil, mouth, extra, animation
const FACES = {
 hello:'hh.... hh.s.. oob... ooc.s. eeb..f hhn..b oor.sn ool.sn OOb.sb hhnDk.',
 joy:'hh.D.b ><.D.s hh.s.p **.D.p OOb.Db ><.D.b hh.wkb **n.sb OOb.ks hhnpk.',
 love:'VV...p VV.s.p VVnskf hh.skf OOV.sp eeV..f VV.DkB oob.kn cc.sk. VV.w.b',
 cool:'oocsG. hhnsG. oorsG. oolsG. o-c.G. --ns.. uu_... uur_.. h-n... oocDGb',
 think:'oou... oou_.a eeul.. oor_.. ooD.S. o-c... uuu... oocz.a OOuoS. ooX_..',
 surprise:'OOcO.. OOto.. OOtO.s OOco.p eetO.. OOboSs OOtz.s eecoSp OOu o.. OOto.b',
 scared:'OOtz.a OOtOSs eetfS. ddtzSs ddcf.s OOtfTs ddt.S. @@.z.s xx.O.. OOtzSb',
 angry:'ssc... ssc_.. ssc f.. sstz.s sslf.. ssrf.. sscOSs s-cf.. ssb_.p ><.f.s',
 sad:'ddcf.. ddbfT. ddd_.. ccn.T. uud f.. ddbzTn ddc.T. cc.fT. ddlf.. dduo..',
 play:'o<cps. >ocps. oXXp.. oDDp.r ooc.kr OOr.wa ool.wa @@.D.r ><.p.b hocsk.'
};
const MOOD_GROUP = { happy:'hello', excited:'joy', loved:'love', cool:'cool', surprised:'surprise',
  scary:'scared', angry:'angry', dunno:'think', whatNow:'think', launch:'joy', cheeky:'play', relief:'hello' };
const OLD = { happy:'eec...', excited:'OOb.Db', loved:'hh.sk.', cool:'oocsG.', surprised:'OOto..',
  scary:'OOtzSs', angry:'ssc...', dunno:'oou_..', whatNow:'oor_..', launch:'OOu.D.', cheeky:'o<cps.', relief:'cc.s..' };
for (const k in FACES) FACES[k] = FACES[k].replace(/ (?=[of]\.\.)/g, '').split(' ');
const ALL = Object.values(FACES).flat().filter((c) => c.length >= 5);
let extra = null, nextIdle = 0;
let displayedCode = null, faceTransition = null;
function showFace(list, ms = 2200) {
  extra = { code: pick2(list), until: performance.now() + ms };
}
const pick2 = (a) => a[Math.floor(Math.random() * a.length)];

const baseReact = react;
react = function (m, ms = 2200) {
  const same = mood === m && performance.now() < manualUntil;
  baseReact(m, ms);
  // half the time the old face, half the time one of the new ones
  if (!same) {
    extra = null;
    if (MOOD_GROUP[m] && Math.random() < 0.4) showFace(FACES[MOOD_GROUP[m]], ms);
  }
};
const baseTap = nextTap;
nextTap = function () {
  extra = null;
  baseTap();
  if (Math.random() < 0.5) showFace(FACES.play);
};

function shape(t, s, side) {
  ctx.beginPath();
  if (t === 'h' || t === 'c') {
    ctx.arc(0, t === 'h' ? s * 0.35 : -s * 0.35, s * 0.8, t === 'h' ? Math.PI * 1.15 : Math.PI * 0.15, t === 'h' ? Math.PI * 1.85 : Math.PI * 0.85);
    ctx.stroke();
  } else if (t === '>' || t === '<') {
    const d = t === '>' ? 1 : -1;
    ctx.moveTo(-d * s * 0.6, -s * 0.5); ctx.lineTo(d * s * 0.5, 0); ctx.lineTo(-d * s * 0.6, s * 0.5);
    ctx.stroke();
  } else if (t === '-') {
    ctx.moveTo(-s * 0.7, 0); ctx.lineTo(s * 0.7, 0); ctx.stroke();
  } else if (t === 'x') {
    ctx.moveTo(-s * 0.5, -s * 0.5); ctx.lineTo(s * 0.5, s * 0.5);
    ctx.moveTo(s * 0.5, -s * 0.5); ctx.lineTo(-s * 0.5, s * 0.5); ctx.stroke();
  } else if (t === '@') {
    for (let a = 0; a < 14; a += 0.3) ctx.lineTo(Math.cos(a) * a * s / 15, Math.sin(a) * a * s / 15);
    ctx.stroke();
  } else if (t === 'V') {
    ctx.moveTo(0, s * 0.8);
    ctx.bezierCurveTo(-s * 1.5, -s * 0.2, -s * 0.6, -s * 1.2, 0, -s * 0.35);
    ctx.bezierCurveTo(s * 0.6, -s * 1.2, s * 1.5, -s * 0.2, 0, s * 0.8);
    ctx.fill();
  } else if (t === '*') {
    for (let i = 0; i < 10; i++) {
      const a = i * Math.PI / 5 - Math.PI / 2, k = i % 2 ? 0.45 : 1;
      ctx.lineTo(Math.cos(a) * s * k, Math.sin(a) * s * k);
    }
    ctx.fill();
  } else {
    const big = t === 'O' ? 1.15 : 0.95, tall = t === 'e' ? 1.3 : 1;
    ctx.save();
    if (t === 's' || t === 'd' || t === 'u') {
      // cut the top of the eye: straight, angry or sad
      const k = t === 'u' ? 0 : (t === 's' ? 1 : -1) * side * 0.45;
      ctx.moveTo(-s * 2, -s * (0.25 + k)); ctx.lineTo(s * 2, -s * (0.25 - k));
      ctx.lineTo(s * 2, s * 2); ctx.lineTo(-s * 2, s * 2); ctx.clip();
      ctx.beginPath();
    }
    ctx.ellipse(0, 0, s * big, s * big * tall, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
    return true; // this eye can hold a pupil
  }
  return false;
}

function pupil(p, s, side, now, spin) {
  if (p === 'n' || p === '.') return;
  let x = { l: -0.4, r: 0.4, X: -side * 0.4, D: side * 0.4 }[p] || 0;
  let y = { u: -0.4, d: 0.4 }[p] || 0;
  x += lookX * 0.35 + Math.sin(now / 1300) * 0.1; y += lookY * 0.35 + Math.sin(now / 1700) * 0.07;
  if (spin) { x = Math.cos(now / 900) * 0.22; y = Math.sin(now / 900) * 0.22; }
  const size = s * (p === 't' ? 0.18 : p === 'b' ? 0.55 : 0.4);
  const glow = ctx.fillStyle;
  ctx.shadowBlur = 0;
  ctx.fillStyle = '#000';
  ctx.beginPath(); ctx.arc(x * s, y * s, size, 0, Math.PI * 2); ctx.fill();
  if (p === 'V') { ctx.fillStyle = '#ff5c8a'; ctx.save(); ctx.translate(x * s, y * s); shape('V', size * 0.7, side); ctx.restore(); }
  ctx.fillStyle = '#fff';
  ctx.beginPath(); ctx.arc(x * s - size * 0.3, y * s - size * 0.3, size * 0.28, 0, Math.PI * 2); ctx.fill();
  ctx.fillStyle = glow;
}

function mouth(m, s) {
  ctx.beginPath();
  if (m === 'o' || m === 'O') { ctx.arc(0, 0, s * (m === 'O' ? 0.45 : 0.22), 0, Math.PI * 2); ctx.fill(); return; }
  if (m === 's') ctx.arc(0, -s * 0.3, s * 0.5, Math.PI * 0.2, Math.PI * 0.8);
  if (m === 'f') ctx.arc(0, s * 0.4, s * 0.5, Math.PI * 1.2, Math.PI * 1.8);
  if (m === 'D') { ctx.arc(0, 0, s * 0.5, 0, Math.PI); ctx.fill(); return; }
  if (m === 'w') { ctx.arc(-s * 0.25, 0, s * 0.25, 0, Math.PI); ctx.moveTo(s * 0.5, 0); ctx.arc(s * 0.25, 0, s * 0.25, 0, Math.PI); }
  if (m === 'z') for (let i = -3; i <= 3; i++) ctx.lineTo(i * s * 0.18, (i % 2) * s * 0.12);
  if (m === '_') { ctx.moveTo(-s * 0.4, 0); ctx.lineTo(s * 0.4, 0); }
  if (m === 'p') { ctx.moveTo(-s * 0.4, 0); ctx.lineTo(s * 0.4, 0); ctx.stroke(); ctx.beginPath(); ctx.arc(s * 0.1, 0, s * 0.22, 0, Math.PI); ctx.fill(); return; }
  ctx.stroke();
}

// Returns false for states that keep the original drawing (sleep, done, custom).
function drawFace(cx, cy, r, gap, now, sleepState) {
  if (extra && now > extra.until) extra = null;
  if (!extra && sleepState === 'awake' && mood === 'happy' && now > nextIdle) {
    if (nextIdle) showFace(['oob..f', 'oor..a', 'ool..a', 'ooc..n', 'eeb..f', 'oou..f', 'o<cps.'], 2600);
    nextIdle = now + 15000 + Math.random() * 15000;
  }
  if (sleepState !== 'awake' || lockedDone) return false;
  const code = extra ? extra.code : OLD[mood];
  if (!code) return false;
  if (code !== displayedCode) {
    faceTransition = {
      from: displayedCode || code,
      to: code,
      startedAt: now
    };
    displayedCode = code;
  }
  if (faceTransition) {
    const progress = Math.min(1, (now - faceTransition.startedAt) / 380);
    const half = progress < 0.5 ? 1 - progress * 2 : progress * 2 - 1;
    const openness = half * half * (3 - 2 * half);
    drawFaceCode(progress < 0.5 ? faceTransition.from : faceTransition.to, cx, cy, r, gap, now, openness);
    if (progress === 1) faceTransition = null;
  } else {
    drawFaceCode(code, cx, cy, r, gap, now, 1);
  }
  return true;
}

function drawFaceCode(code, cx, cy, r, gap, now, openness) {
  const [L, R, p, m, x, a] = code.padEnd(6, '.');
  const s = r * 0.95;
  let dx = lookX * r * 0.2, dy = lookY * r * 0.2;
  if (a === 'b') dy -= Math.abs(Math.sin(now / 460)) * r * 0.1;
  if (a === 's') dx += Math.sin(now / 170) * r * 0.025;
  if (a === 'f') dy += Math.sin(now / 780) * r * 0.07;
  if (a === 'n') dy += Math.sin(now / 680) * r * 0.055;
  if (a === 'a') dx += Math.sin(now / 900) * r * 0.12;
  // every face breathes a little, also those without their own animation
  dy += Math.sin(now / 900) * r * 0.035;
  const zoom = (a === 'p' ? 1 + Math.sin(now / 520) * 0.04 : 1) + Math.sin(now / 1100) * 0.018;
  ctx.save();
  ctx.globalAlpha *= 0.35 + 0.65 * openness;
  ctx.fillStyle = ctx.strokeStyle = ctx.shadowColor = eyeColor;
  ctx.lineWidth = s * 0.3;
  ctx.lineCap = ctx.lineJoin = 'round';
  [L, R].forEach((t, i) => {
    const side = i ? 1 : -1;
    ctx.save();
    ctx.translate(cx + side * gap + dx, cy + dy);
    const open = !'hc-><'.includes(t);
    ctx.scale(zoom, zoom * Math.max(0.06, openness * (open ? 1 - blink : 1)));
    ctx.shadowBlur = s * 0.45;
    if (shape(t, s, side)) pupil(p, s, side, now, a === 'r');
    ctx.restore();
  });
  ctx.shadowBlur = s * 0.35;
  if (m !== '.') { ctx.save(); ctx.translate(cx + dx, cy + r * 1.45 + dy); mouth(m, r); ctx.restore(); }
  if (x === 'G') {
    ctx.lineWidth = s * 0.14;
    ctx.beginPath();
    [-1, 1].forEach((side) => ctx.rect(cx + side * gap + dx - s * 1.15, cy + dy - s * 0.8, s * 2.3, s * 1.5));
    ctx.moveTo(cx + dx - gap + s * 1.15, cy + dy - s * 0.4); ctx.lineTo(cx + dx + gap - s * 1.15, cy + dy - s * 0.4);
    ctx.stroke();
  }
  if (x === 'k' || x === 'B') {
    ctx.fillStyle = 'rgba(255,100,140,0.7)';
    [-1, 1].forEach((side) => { ctx.beginPath(); ctx.ellipse(cx + side * gap * 1.25 + dx, cy + r * 1.2 + dy, s * 0.4, s * 0.2, 0, 0, Math.PI * 2); ctx.fill(); });
  }
  if (x === 'T' || x === 'S') {
    const fall = (now / 900) % 1;
    const tx = x === 'T' ? cx - gap : cx + gap + r;
    const ty = x === 'T' ? cy + r * (0.9 + fall) : cy - r * (1.2 - fall * 0.5);
    ctx.beginPath(); ctx.arc(tx + dx, ty, s * 0.2, 0, Math.PI); ctx.lineTo(tx + dx, ty - s * 0.45); ctx.fill();
  }
  ctx.restore();
  return true;
}
