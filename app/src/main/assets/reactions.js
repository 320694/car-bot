// Instant offline reactions for a car screen. Each one picks from a few faces.
const R = (faces, ms = 3000) => {
  if (lockedDone || clockUntil) return;
  markActive();
  showFace(faces, ms);
};
const F = FACES;
const MIN = 60000;
const car = { start: Date.now(), moving: false, stopAt: Date.now(), moveAt: 0, stops: [], brakes: [],
  turns: [], highway: false, last: {}, hour: new Date().getHours() };

// run a reaction at most once per "gap"
function once(name, gap, faces, ms) {
  const now = Date.now();
  if (now - (car.last[name] || 0) < gap) return;
  car.last[name] = now;
  R(faces, ms);
}

function greet() {
  const h = new Date().getHours();
  if (h >= 5 && h < 12) R(F.joy, 4000);            // good morning
  else if (h >= 12 && h < 18) R(F.hello, 4000);    // afternoon
  else if (h >= 18 && h < 22) R(F.cool, 4000);     // evening
  else R(['uuu...', 'uur_..', 'eec...'], 4000);    // night
}

const baseMotion = onMotion;
onMotion = function (lat, fwd, kmh) {
  baseMotion(lat, fwd, kmh);
  const now = Date.now();
  if (!car.moving && kmh > 8) {
    car.moving = true;
    const stopped = now - car.stopAt;
    if (!car.moveAt) { car.moveAt = now; R(F.joy, 2500); }          // drive starts
    else if (stopped > 60000) R(['OOb.Db', 'hhn..b', 'o<cps.']);     // off again after a long wait
  } else if (car.moving && kmh < 3) {
    car.moving = false;
    car.stopAt = now;
    car.stops = car.stops.filter((t) => now - t < 5 * MIN).concat(now);
    if (car.stops.length >= 4) once('jam', 5 * MIN, ['uu_...', 'ssc_..', 'ddc...']);   // traffic jam
  }
  if (kmh > 90 && !car.highway) { car.highway = true; once('highway', 10 * MIN, F.cool); }
  if (kmh < 50 && car.highway) { car.highway = false; once('city', 10 * MIN, F.hello); }
  if (fwd < -3) {
    car.brakes = car.brakes.filter((t) => now - t < 3 * MIN);
    if (!car.brakes.length || now - car.brakes[car.brakes.length - 1] > 5000) car.brakes.push(now);
    if (car.brakes.length >= 3) once('brakes', 5 * MIN, ['dduo..', 'ddbfT.', 'OOtfTs']);   // nervous drive
  }
  if (Math.abs(lat) > 2) {
    car.turns = car.turns.filter((t) => now - t < MIN);
    if (!car.turns.length || now - car.turns[car.turns.length - 1] > 4000) car.turns.push(now);
    if (car.turns.length >= 5) once('winding', 5 * MIN, ['@@.D.r', 'oXXp..', 'xx.O..']);   // winding road
  }
};

setInterval(() => {
  const now = Date.now();
  const d = new Date();
  if (!car.moving && car.moveAt) {
    const wait = now - car.stopAt;
    if (wait > 60000) once('light', 10 * MIN, ['oou..a', 'oolz.a']);          // waiting
    if (wait > 5 * MIN) once('longWait', 20 * MIN, ['uu_...', 'cc.o..']);    // long wait
  }
  if (car.moving) {
    const calm = car.brakes.every((t) => now - t > 10 * MIN);
    if (calm && now - car.moveAt > 10 * MIN) once('smooth', 20 * MIN, F.love);   // smooth driving
    if (now - car.start > 120 * MIN) once('break', 30 * MIN, ['uuuO..', 'ccnO..', 'dduo..'], 5000);
  }
  if (d.getHours() !== car.hour) {
    car.hour = d.getHours();
    R(car.hour === 0 ? ['uuu...', 'cc.o..'] : ['OOu.o.', 'oou...'], 3000);   // new hour / midnight
  }
  if (d.getDay() === 5 && d.getHours() >= 14) once('shabbat', 180 * MIN, ['hh.skf', 'VVnskf'], 4000);
}, 5000);

// instant answers to words, when addressed with "בוט"
const WORDS = [
  [/תודה/, F.love], [/כל הכבוד|אלוף|מלך/, ['hhnDk.', '**n.sb', 'oocDGb']],
  [/אוף|פקק|נמאס/, ['ddc.T.', 'uu_...']], [/עייף|עייפה/, ['ddcf.s', 'dduo..']],
  [/אוהבת? אותך/, F.love], [/בוקר טוב/, F.joy], [/לילה טוב/, ['cc.sk.', 'hh.wkb']],
  [/סליחה/, ['ddbzTn', 'hh.s..']], [/משעמם/, F.play], [/יאללה|נוסעים/, ['OOb.Db', 'oocsG.']],
  [/^(היי|הי|שלום|אהלן)/, F.hello], [/מה קורה|מה נשמע|מה שלומך/, F.joy],
  [/מפחיד|פחד/, F.scared], [/כועס|עצבני/, F.angry], [/חמוד|מתוק/, ['hhnskf', 'VVnskf']]
];
// AI mode: Gemini is used only after "תתחבר לגימיני", and only when nothing local matches
const aiOn = () => { try { return localStorage.getItem('ai') === '1'; } catch (e) { return false; } };
const dot = document.createElement('div');
// small dot at the upper left of the face: steady = microphone on, blinking = connected to AI
dot.style.cssText = 'position:fixed;width:3vmin;height:3vmin;min-width:4px;min-height:4px;' +
  'left:calc(50vw - 25vmin);top:calc(50vh - 35vmin);border-radius:50%;background:#2ee66b;' +
  'box-shadow:0 0 1.5vmin #2ee66b;pointer-events:none;z-index:9';
document.body.appendChild(dot);
const micIsOn = () => {
  const native = window.CarBotNative;
  if (native && native.micOn) return native.micOn();
  return document.getElementById('micBtn').classList.contains('on');
};
let blinkOn = true;
const showDot = () => {
  blinkOn = !blinkOn;
  dot.style.opacity = !micIsOn() ? '0' : aiOn() && !blinkOn ? '0.1' : '1';
};
showDot();
setInterval(showDot, 600);
function setAi(on) {
  try { localStorage.setItem('ai', on ? '1' : '0'); } catch (e) {}
  showDot();
}

const baseAsk = askSmart;
let lastAsk = 0;
askSmart = function (text) {
  if (!aiOn()) return false;
  if (Date.now() - lastAsk < 4000) return true;   // do not flood the free quota
  lastAsk = Date.now();
  return baseAsk(text);
};

const AI_NAME = /ג['׳]?י{0,2}מי{1,2}ני|gemini|\bai\b|a\.i|איי ?איי|בינה מלאכותית/i;
const LOCAL = /מי?קרו?פון|שעה|מצב (ה)?(מסך|מלא|בועה)|^תאשרי?$/;
const baseVoice = handleVoice;
handleVoice = function (raw) {
  const txt = String(raw || '').trim()
    .replace(/^(?:(?:היי|הי)\s+)?(?:בוט|ג['׳]ימי|גימי)(?=[ ,]|$)[ ,]*/, '');
  if (!txt) { R(F.hello, 2000); return; }          // just called by name
  if (/תתחברי?/.test(txt) && AI_NAME.test(txt)) {
    setAi(true);
    R(['OOb.Db', 'hhn..b'], 3000);
    // tries Gemini once, so a missing key shows the "don't know" face
    if (!baseAsk('התחברת')) { setAi(false); react('dunno', 3000); }
    return;
  }
  if (/תתנתקי?/.test(txt) || (/(תנתק|תסגור|תכבה)/.test(txt) && AI_NAME.test(txt))) {
    setAi(false);
    R(['cc.sk.', 'hh.wkb'], 3000);
    return;
  }
  // short everyday phrases react at once, without any name before them
  const hit = !ADDRESS.test(txt) && txt.split(/\s+/).length <= 3 && WORDS.find(([re]) => re.test(txt));
  if (hit) R(hit[1], 3500);
  else if (aiOn() && !ADDRESS.test(txt) && !LOCAL.test(txt)) askSmart(txt);
  else baseVoice(txt);
};

// petting: slide a finger back and forth on the full screen
let pet = { x: 0, dir: 0, turns: [] };
canvas.addEventListener('pointermove', (e) => {
  if (!e.buttons) return;
  const d = e.clientX - pet.x;
  if (Math.abs(d) < 20) return;
  const dir = Math.sign(d), now = Date.now();
  if (pet.dir && dir !== pet.dir) pet.turns = pet.turns.filter((t) => now - t < 2000).concat(now);
  pet.x = e.clientX;
  pet.dir = dir;
  if (pet.turns.length >= 3) once('pet', 4000, ['hhnskf', 'VVnskf', 'cc.sk.']);
});

try {
  const now = Date.now();
  const seen = Number(localStorage.getItem('seen') || 0);
  const fresh = now - seen > 30 * MIN;
  if (fresh) setTimeout(greet, 1500);
  else car.start = Number(localStorage.getItem('start') || now);
  localStorage.setItem('start', car.start);
  localStorage.setItem('seen', now);
  setInterval(() => localStorage.setItem('seen', Date.now()), MIN);
} catch (e) {
  setTimeout(greet, 1500);
}
