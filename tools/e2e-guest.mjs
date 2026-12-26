/** Checks the public demo (deploy/single.Dockerfile) as a guest, in Chrome and in WebKit. Changes nothing.
 *  PW=<path to playwright-core> node tools/e2e-guest.mjs [baseUrl] [screenshotDir] */
import { createRequire } from 'node:module'
import { mkdirSync, readFileSync } from 'node:fs'
const require = createRequire(import.meta.url), pw = require(process.env.PW ?? 'playwright-core'), base = process.argv[2] ?? 'http://localhost:8080/', out = process.argv[3]
const axe = readFileSync(require.resolve('axe-core/axe.min.js'), 'utf8')
if (out) mkdirSync(out, { recursive: true })
const run = async (engine) => {
  let failed = 0
  const check = (name, ok, info = '') => { if (!ok) failed++; console.log(ok ? 'PASS' : 'FAIL', engine, name, info) }
  const b = await pw[engine].launch(engine === 'chromium' ? { channel: 'chrome', headless: true, args: ['--use-angle=metal', '--enable-gpu', '--ignore-gpu-blocklist'] } : { headless: true })
  const p = await (await b.newContext({ viewport: { width: 1440, height: 900 } })).newPage(), errors = []
  p.setDefaultTimeout(20000); p.on('pageerror', (e) => errors.push(e.message)); p.on('console', (m) => m.type() === 'error' && errors.push(m.text().slice(0, 200)))
  try {
    await p.goto(base); await p.waitForSelector('.loader.is-done', { state: 'attached' }); check('the film plays', await p.evaluate(() => window.__film.stats.loaded > 0))
    await p.locator('.bar .link').click(); await p.waitForSelector('.order .total'); check('the car opens with a price', /€/.test(await p.locator('.total').textContent()))
    await p.goto(base + 'admin.html'); await p.locator('button', { hasText: 'Look around as a guest' }).click(); await p.waitForSelector('.bars'); check('a guest enters the desk', await p.locator('.guest').isVisible())
    if (out) await p.screenshot({ path: `${out}/guest-${engine}.png` })
    await p.evaluate(axe); const v = await p.evaluate(() => axe.run({ runOnly: ['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa'] })); check('axe', !v.violations.length, v.violations.map((x) => x.id).join(' '))
    await p.goto(base + 'admin.html#requests'); await p.locator('.rows button').first().click(); await p.waitForSelector('.detail'); check('names are initials and nothing can be changed', /^\S\.( \S\.)*$/.test(await p.locator('.detail h2').textContent()) && !(await p.locator('.detail .act, .detail textarea').count()), await p.locator('.detail h2').textContent())
    await p.goto(base + 'admin.html#calendar'); await p.waitForSelector('.week'); for (let i = 0; i < 2 && !(await p.locator('.cell.is-booked').count()); i++) { await p.locator('button', { hasText: 'Later week' }).click(); await p.waitForTimeout(700) } check('the calendar shows bookings without buttons', (await p.locator('.cell.is-booked').count()) > 0 && !(await p.locator('button.cell').count()))
    await p.goto(base + 'admin.html#catalogue'); await p.waitForSelector('.group'); check('the catalogue has no edit buttons', !(await p.locator('.group button').count()))
    await p.locator('.me button').click(); await p.waitForSelector('.signin'); check('leaving works', !(await p.locator('.desk').count()))
    check('no console errors', !errors.length, errors.slice(0, 2).join(' | '))
  } catch (e) { check('finished', false, e.message.slice(0, 300)) }
  await b.close(); return failed
}
const failed = (await Promise.all(['chromium', 'webkit'].map(run))).reduce((a, x) => a + x, 0)
console.log(failed ? `${failed} check(s) failed` : 'all checks passed'); process.exit(failed ? 1 : 0)
