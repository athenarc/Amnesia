// The texts that a pie shows under the mouse (a canvas has no text to look at).
async function pieTips(page, selector) {
  await page.waitForTimeout(800); // the dialog has stopped moving
  const canvas = page.locator(selector);
  const box = await canvas.boundingBox();
  const tips = new Set();
  for (const [x, y] of [[0.45, 0.3], [0.55, 0.3], [0.45, 0.7], [0.55, 0.7], [0.48, 0.5], [0.52, 0.5]]) {
    await page.mouse.move(box.x + box.width * x, box.y + box.height * y, { steps: 3 });
    await page.waitForTimeout(150);
    tips.add(await canvas.evaluate((c) => {
      const tip = Chart.getChart(c).tooltip;
      return tip.opacity > 0 ? [...tip.title, ...tip.body.flatMap((part) => part.lines)].join(' ') : '';
    }));
  }
  return [...tips].join(' ');
}

module.exports = { pieTips };
