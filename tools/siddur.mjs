// מוציא את נוסח התפילה מישתבח ועד גאל ישראל מוויקיטקסט העברי אל android/app/src/main/assets.
// שימוש: node tools/siddur.mjs            שולף מהרשת, בודק וכותב
//        node tools/siddur.mjs --check    בודק ומציג בלי לכתוב
// הטקסט ברישיון CC BY-SA 4.0: https://creativecommons.org/licenses/by-sa/4.0/deed.he (פירוט ב"קרדיטים.md").
// הדפים נשלפים לפי מספר גרסה קבוע, אבל חלק מהנוסח בא מדפים שמשובצים בהם ויכול להשתנות.
// לכן כל קטע נבדק מול המילים שהוא חייב להתחיל ולהסתיים בהן, וכל תיקון חייב להימצא בדיוק כמספר הפעמים הרשום. אי התאמה עוצרת הכול.
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const OUT = path.join(path.dirname(fileURLToPath(import.meta.url)), '../android/app/src/main/assets')
const CHECK = process.argv.includes('--check')
const CACHE = process.argv.find(a => a.startsWith('--cache='))?.slice(8)

// לכל קטע: תחילת הטקסט וסופו, בלי ניקוד. מה שבין סוף קטע לתחילת הבא (שבת, כותרות) לא נלקח.
const segs = (o = {}) => Object.entries({
  yishtabach: ['ישתבח שמך לעד', 'חי העולמים'],
  maamakim: ['שיר המעלות', 'עונתיו'],
  kaddish: ['יתגדל', 'בעלמא ואמרו אמן'],
  barchu: ['חזן ברכו את', 'ברוך יי המברך לעולם ועד'],
  yotzer: ['ברוך אתה', 'ובורא את הכל'],
  hameir: ['המאיר לארץ', 'יפארוך סלה'],
  titbarach: ['תתברך לנצח', 'ואומרים ביראה'],
  kedusha: ['קדוש קדוש', 'ממקומו'],
  lakel: ['לאל ברוך', 'יוצר המאורות'],
  ahava: ['אהבת עולם', 'בעמו ישראל באהבה'],
  shema: ['הקורא ביחידות', 'לעולם ועד'],
  veahavta: ['ואהבת', 'ובשעריך'],
  vehaya: ['והיה אם', 'כימי השמים על הארץ'],
  vayomer: ['ויאמר', 'שחוזר על יי אלהיכם אמת'],
  emet: ['אמת ויציב', 'זולתך סלה'],
  ezrat: ['עזרת אבותינו', 'ואמרו כלם'],
  mikamocha: ['מי כמכה', 'גאל ישראל'],
  ...o,
})

// תיקוני ניקוד והקלדה בלבד: [מה כתוב במקור, מה צריך להיות, כמה פעמים]. המילים עצמן לא משתנות.
const BOOKS = {
  ashkenaz: { name: 'אשכנז', page: 'סידור/נוסח אשכנז/חול/שחרית', rev: 3101159,
    map: segs({ titbarach: ['תתברך צורנו', 'ואומרים ביראה'], ahava: ['אהבה רבה אהבתנו', 'בעמו ישראל באהבה'], emet: ['אמת ויציב', 'זולתך'] }),
    fix: [
      ['וְהַמִּתְנַשֵּׁא', 'וְהַמִּתְנַשֵּׂא', 1],
      ['גּוֺאֵל', 'גּוֹאֵל', 1],
      ['משֶׁה', 'מֹשֶׁה', 1],
      ['וְלא', 'וְלֹא', 1],
      ['וּמושִׁיעַ', 'וּמוֹשִׁיעַ', 1],
      ['<s>בעשי"ת:</s> וּלְעֵלָּא מִכָּל', '(<s>בעשי"ת:</s> וּלְעֵלָּא מִכָּל)', 1],
    ] },
  sefard: { name: 'ספרד', page: 'סידור/נוסח ספרד/חול/שחרית', rev: 3004262, map: segs(), fix: [
      ['וְהַמִּתְנַשֵּׁא', 'וְהַמִּתְנַשֵּׂא', 1],
      ['גּוֺאֵל', 'גּוֹאֵל', 1],
      ['משֶׁה', 'מֹשֶׁה', 1],
      ['וְלא', 'וְלֹא', 1],
      ['וּמושִׁיעַ', 'וּמוֹשִׁיעַ', 1],
      ['<s>בעשי"ת:</s> וּלְעֵלָּא מִכָּל', '(<s>בעשי"ת:</s> וּלְעֵלָּא מִכָּל)', 1],
      ['<s>בחול:</s> ', '', 1],
    ] },
  mizrach: { name: 'עדות המזרח', page: 'סידור/נוסח עדות המזרח/חול/שחרית', rev: 2863596,
    map: segs({ yishtabach: ['ישתבח שמך לעד', 'חי העולמים אמן'], kaddish: ['יתגדל', 'בעלמא ואמרו אמן ועונים אמן'], barchu: ['שליח הציבור אומר', 'שליח הציבור חוזר ברוך יי המברך לעולם ועד'], shema: ['שמע ישראל', 'לעולם ועד'], vayomer: ['ויאמר', 'כופל יי אלהיכם אמת'], emet: ['ויציב ונכון', 'זולתך סלה'] }),
    fix: [
      ['משֶׁה', 'מֹשֶׁה', 1],
      ['וְלא', 'וְלֹא', 1],
      ['וּמושִׁיעַ', 'וּמוֹשִׁיעַ', 2],
      ['<s>ביום כיפור:</s> (בקול רם) <s>שאר הימים:</s> (בלחש:)', '<s>בלחש:</s>', 1],
      ['ועַד ', 'וְעַד ', 1],
      ['אמן.', 'אָמֵן.', 1],
      ['בְּחַיֵיכוֹן', 'בְּחַיֵּיכוֹן', 1],
      ['וּבְחַיֵי ', 'וּבְחַיֵּי ', 1],
      ['בַּעֲגַלָא', 'בַּעֲגָלָא', 1],
      ['עָלְמַיָא', 'עָלְמַיָּא', 1],
      ['מַעֲשֵׁה', 'מַעֲשֵׂה', 1],
      ['מַעֲשֶׂה', 'מַעֲשֵׂה', 1],
      ['מַעֲשי', 'מַעֲשֵׂי', 1],
      ['וְהַמִּתְנַשֵׁא', 'וְהַמִּתְנַשֵּׂא', 1],
      ['מִימות', 'מִימוֹת', 1],
      ['מִשגַּבֵּ', 'מִשְׂגַּבֵּ', 1],
      ['מִשגָּב', 'מִשְׂגָּב', 1],
      ['צִבאוֹת', 'צִבְאוֹת', 1],
      ['קְדושִׁים', 'קְדוֹשִׁים', 1],
      ['. כֻלָּם', '. כֻּלָּם', 1],
      ['הַגָּדול', 'הַגָּדוֹל', 1],
      ['הַגִּבּור', 'הַגִּבּוֹר', 2],
      ['וְהַנּורָא', 'וְהַנּוֹרָא', 1],
      ['קָדושׁ', 'קָדוֹשׁ', 1],
      ['בְּשׂפָה', 'בְּשָׂפָה', 1],
      ['מִתְנַשְּאִים', 'מִתְנַשְּׂאִים', 1],
      ['הַ שְׂרָפִים', 'הַשְּׂרָפִים', 1],
      ['חֲדָשׁות', 'חֲדָשׁוֹת', 1],
      ['עֹולָם', 'עוֹלָם', 1],
      ['עולָ', 'עוֹלָ', 7],
      ['עולְמֵי', 'עוֹלְמֵי', 1],
      ['לַעֲשׂות', 'לַעֲשׂוֹת', 1],
      ['אֱלהֵ', 'אֱלֹהֵ', 4],
      ['אֱלהִים', 'אֱלֹהִים', 1],
      ['וֵאלהֵי', 'וֵאלֹהֵי', 1],
      ['בְּעַמּו ', 'בְּעַמּוֹ ', 1],
      ['יַעֲקב', 'יַעֲקֹב', 1],
      ['וּשְׁמו ', 'וּשְׁמוֹ ', 1],
      ['דּוֹרותֵינוּ', 'דּוֹרוֹתֵינוּ', 1],
      ['דּורות', 'דּוֹרוֹת', 1],
      ['יִשרָאֵל', 'יִשְׂרָאֵל', 3],
      [' טוב ', ' טוֹב ', 1],
      ['אֲבותֵינוּ', 'אֲבוֹתֵינוּ', 1],
      ['פּודֵנוּ', 'פּוֹדֵנוּ', 1],
      ['מֵֵ', 'מֵ', 1],
      ['מושָׁבֶךָ', 'מוֹשָׁבֶךָ', 1],
      ['לְמִצְותֶיךָ', 'לְמִצְוֹתֶיךָ', 1],
      ['וְתורָתְךָ', 'וְתוֹרָתְךָ', 1],
      ['לִבּו:', 'לִבּוֹ:', 1],
      ['לְאָבות', 'לְאָבוֹת', 1],
      ['בְּכורֵיהֶם', 'בְּכוֹרֵיהֶם', 1],
      ['וּבְכורְךָ', 'וּבְכוֹרְךָ', 1],
      ['ומַגְבִּיהַּ', 'וּמַגְבִּיהַּ', 1],
      ['מָרום', 'מָרוֹם', 1],
      ['מוצִיא', 'מוֹצִיא', 1],
      ['תְּהִלּות', 'תְּהִלּוֹת', 1],
      ['עֶלְיון', 'עֶלְיוֹן', 1],
    ] },
}

const POINT = /[\u0591-\u05BD\u05BF\u05C1\u05C2\u05C4\u05C5\u05C7]/g
const bare = s => s.replace(/<[^>]+>/g, '').replace(POINT, '').replace(/־/g, ' ').replace(/[^א-ת ]/g, '').replace(/\s+/g, ' ').trim()
// השם המלא, עם ניקוד או בלעדיו. בקבצים כותבים רק יְיָ
const NAME = /(?<![א-ת][\u05B0-\u05C7]*)י[\u05B0-\u05C7]*ה[\u05B0-\u05C7]*ו[\u05B0-\u05C7]*ה[\u05B0-\u05C7]*(?![א-ת])/g
const plain = s => s.replace(/<[^>]+>/g, '').replace(/\s+/g, ' ').trim()

async function html(b) {
  const f = CACHE && path.join(CACHE, b.rev + '.json')
  if (f && fs.existsSync(f)) return JSON.parse(fs.readFileSync(f, 'utf8')).parse.text
  const r = await fetch(`https://he.wikisource.org/w/api.php?action=parse&oldid=${b.rev}&prop=text&format=json&formatversion=2`, { headers: { 'User-Agent': 'siddur-text-extract/1.0' } })
  if (!r.ok) throw new Error(`${b.page}: השרת החזיר ${r.status}`)
  const t = await r.text(); if (f) fs.writeFileSync(f, t)
  return JSON.parse(t).parse.text
}

/** מ-HTML לשורות עם <b> לפתיחה מודגשת ו-<s> להוראה. מראי מקומות, גרסאות אחרות, טעמים, כותרות והערות שוליים יורדים. */
function clean(s) {
  s = s.replace(/<style[\s\S]*?<\/style>|<!--[\s\S]*?-->|<h[1-6][\s\S]*?<\/h[1-6]>|<sup[\s\S]*?<\/sup>|<ol[\s\S]*?<\/ol>/g, '')
    .replace(/<span class="mw-editsection">[\s\S]*?\]<\/span><\/span>/g, '')
    .replace(/&#160;|&nbsp;|&#32;/g, ' ').replace(/&#95;/g, '_').replace(/&#44;/g, ',').replace(/&quot;/g, '"').replace(/&amp;/g, '&')
    .replace(/[\u2000-\u200F\u2060\u3000\u00A0\s]+/g, ' ')
    .replace(/<small>\s*<font color="green">[\s\S]*?<\/font>\s*<\/small>/g, '')
    .replace(/<small>\s*<font color="black">([\s\S]*?)<\/font>\s*<\/small>/g, (_, t) => `<s>${plain(t)}</s>`)
    .replace(/<\/?(span|font|a|i|big|link|td|tr|tbody|table)\b[^>]*>/g, '')
    .replace(/<small>\s*\[<s>נ"א:<\/s>[^\]]*\]\s*<\/small>/g, '')
    .replace(/\(<small>נ״א:<\/small>[^)]*\)/g, '')
    .replace(/<small>((?:(?!<\/?small>)[\s\S])*)<\/small>/g, (_, t) => ` <s>${plain(t).replace(/^\((.*)\)$/, '$1')}</s> `)
    .replace(/<\/?small>/g, '')
    .replace(/<b>([\s\S]*?)<\/b>/g, (_, t) => bare(t).length < 3 ? t : `<b>${t}</b>`)
    .replace(/<(br|\/p|p|\/?center|\/?div|\/?dl|\/?dd|\/?blockquote)\b[^>]*>/g, '\n')
    .replace(/<(?!\/?[bs]>)[^>]+>/g, '')
    .replace(/\((תהלים|תהילים|דברים|במדבר|שמות|ישעיהו|יחזקאל|ירמיהו|ר״ת)[^)]*\)/g, '')
    .replace(/[\u0591-\u05AF\u05C0]/g, '').replace(/ﬠ/g, 'ע').replace(/\u05C3/g, ':').replace(NAME, 'יְיָ')
  return s.split('\n').map(l => l.split(/(<s>.*?<\/s>)/).map((p, i) => i % 2 ? p
    : p.replace(/"/g, '').split(' ').filter(w => !/^[א-ת]{1,2}$/.test(w)).join(' ')).join('')) // מספרי פסוקים
    .join('\n').replace(/[ ]+/g, ' ').replace(/ ([,.:;)])/g, '$1').replace(/([א-ת\u05B0-\u05C7])([,.:;])(?=[א-ת])/g, '$1$2 ').replace(/ ?\n ?/g, '\n').replace(/\n+/g, '\n')
}

/** מקומות הביטוי w (בלי ניקוד) מהמקום from: [התחלה, סוף] בטקסט המקורי. */
function find(s, w, from) {
  let p = ''; const at = []; let tag = false
  for (let i = from; i < s.length; i++) {
    if (s[i] === '<') tag = true
    if (!tag) { const c = /[\s־]/.test(s[i]) ? ' ' : s[i]; if (/[א-ת ]/.test(c) && !(c === ' ' && (p === '' || p.endsWith(' ')))) { p += c; at.push(i) } }
    if (s[i] === '>') tag = false
  }
  const k = (' ' + p).indexOf(' ' + w); if (k < 0) return null
  let a = at[k], z = at[k + w.length - 1] + 1
  for (let m; (m = /(<[bs]>|\()$/.exec(s.slice(from, a)));) a -= m[0].length
  z += /^([\u05B0-\u05C7]|<\/[bs]>|[.:,)"])*/.exec(s.slice(z))[0].length
  return [a, z]
}

const report = {}
for (const [file, b] of Object.entries(BOOKS)) {
  let t = clean(await html(b))
  t = t.slice(find(t, 'ישתבח שמך לעד', 0)[0])
  t = t.slice(0, find(t, 'גאל ישראל', find(t, 'צבאות שמו', 0)[1])[1])
  for (const [x, y, n] of b.fix) {
    const c = t.split(x).length - 1; if (c !== n) throw new Error(`${b.name}: "${x}" נמצא ${c} פעמים במקום ${n}`)
    t = t.split(x).join(y)
  }
  // חלוקה לקטעים. הטקסט שבין קטע לקטע מוצג, כדי שלא יישמט משהו בלי לשים לב
  const lines = [`# נוסח ${b.name}, מתוך ויקיטקסט העברי: https://he.wikisource.org/w/index.php?oldid=${b.rev}`,
    '# רישיון CC BY-SA 4.0: https://creativecommons.org/licenses/by-sa/4.0/deed.he', '# נעשו שינויים: חולק לקטעים, הוסרו מראי מקומות וגרסאות אחרות, תוקנו שגיאות ניקוד, והשם נכתב יְיָ. הפירוט ב-tools/siddur.mjs']
  let at = 0; report[file] = {}
  for (const [id, [first, last]] of b.map) {
    const s = find(t, first, at); if (!s) throw new Error(`${b.name}, ${id}: לא נמצאה ההתחלה "${first}"`)
    const e = find(t, last, s[0]); if (!e) throw new Error(`${b.name}, ${id}: לא נמצא הסוף "${last}"`)
    const gap = plain(t.slice(at, s[0])); if (/[א-ת]/.test(gap)) console.log(`${b.name}, לפני ${id} לא נלקח: ${gap.length > 160 ? gap.slice(0, 80) + ' ... ' + gap.slice(-80) : gap}`)
    let body = t.slice(s[0], e[1]).trim(); at = e[1]
    // פתיחה מודגשת: בקריאת שמע כל הפסוק, ובשאר המילה הראשונה
    if (id === 'shema') body = body.split('\n').map(l => bare(l).startsWith('שמע ישראל') ? `<b>${l}</b>` : l).join('\n')
    else if (!/^(<s>|<b>)/.test(body)) body = body.replace(/^[^\s.,:]+/, w => `<b>${w}</b>`)
    for (const g of ['b', 's']) if (body.split(`<${g}>`).length !== body.split(`</${g}>`).length) throw new Error(`${b.name}, ${id}: תגית ${g} לא סגורה`)
    if (/ {2}|[|{}&]|<(?!\/?[bs]>)/.test(body)) throw new Error(`${b.name}, ${id}: נשאר סימן מיותר`)
    lines.push(`= ${id}`, ...body.split('\n'))
    report[file][id] = bare(body.replace(/<s>.*?<\/s>/g, ' ').replace(/\n/g, ' ')).split(' ').length
  }
  // מניין המילים בשתי הפרשיות קבוע
  if (report[file].veahavta !== 42 || report[file].vehaya !== 122) throw new Error(`${b.name}: מניין המילים בקריאת שמע לא מתאים`)
  b.out = lines.join('\n') + '\n'
  // בכל צורה שהיא, גם עם אותיות שימוש
  if (/יה(?:וה)(?![א-ת])/.test(b.out.replace(POINT, ''))) throw new Error(`${b.name}: נשאר השם המלא`)
}
for (const [file, b] of Object.entries(BOOKS)) if (!CHECK) fs.writeFileSync(path.join(OUT, `${file}.txt`), b.out)
else if (CACHE) fs.writeFileSync(path.join(CACHE, `${file}.txt`), b.out)
console.log(CHECK ? 'נבדק, לא נכתב. מילים בכל קטע:' : 'נבדק ונכתב. מילים בכל קטע:'); console.table(report)
