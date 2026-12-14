// The charity dashboard's charts (templates/dashboard/index.html). A plain script, no libraries.
// The data is read from the page's "View as table" tables (one per range, tr[data-raised] rows, amounts in pence).
// The tables list the newest period first, so the rows are reversed to draw oldest to newest.
// Raised per period is a bar chart; total raised is a line with a light area under it. Both have hover tooltips.
(() => {
    const SVG_NS = 'http://www.w3.org/2000/svg';
    const COLOUR = '#059669'; // emerald-600, the site's colour
    const GRID = '#e7e5e4';   // stone-200
    const INK = '#78716c';    // stone-500, axis labels
    const SURFACE = '#ffffff';
    const PAD = { top: 8, right: 12, bottom: 24, left: 52 };
    const BAR_MAX = 24;
    const GAP = 2;
    const RADIUS = 4;

    const section = document.getElementById('charts');
    if (!section) return;
    const raisedChart = document.getElementById('raised-chart');
    const cumulativeChart = document.getElementById('cumulative-chart');

    const money = (pence) => '\u00a3' + (pence / 100).toLocaleString('en-GB', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    // Axis labels: whole pounds, shortened past £1,000
    const axisMoney = (pence) => {
        const pounds = pence / 100;
        if (pounds >= 1000) return '\u00a3' + (pounds / 1000).toLocaleString('en-GB', { maximumFractionDigits: 1 }) + 'k';
        return '\u00a3' + pounds.toLocaleString('en-GB', { maximumFractionDigits: pounds < 10 ? 2 : 0 });
    };

    function readPoints(range) {
        return [...section.querySelectorAll(`table[data-timeline="${range}"] tr[data-raised]`)].reverse().map(tr => ({
            label: tr.dataset.label,
            raised: Number(tr.dataset.raised),
            donations: Number(tr.dataset.donations),
            cumulative: Number(tr.dataset.cumulative),
        }));
    }

    // A round top for the y axis and four steps up to it (1, 2, 2.5 or 5 times a power of ten)
    function niceScale(max) {
        if (max <= 0) return { top: 1000, ticks: [0, 250, 500, 750, 1000] }; // £10 when there's nothing yet
        const rough = max / 4;
        const power = 10 ** Math.floor(Math.log10(rough));
        const step = [1, 2, 2.5, 5, 10].map(m => m * power).find(s => s >= rough);
        const top = Math.ceil(max / step) * step;
        const ticks = [];
        for (let v = 0; v <= top + step / 2; v += step) ticks.push(v);
        return { top, ticks };
    }

    function el(name, attrs, parent) {
        const node = document.createElementNS(SVG_NS, name);
        for (const [k, v] of Object.entries(attrs)) node.setAttribute(k, v);
        if (parent) parent.appendChild(node);
        return node;
    }

    // The frame both charts share: an svg the size of the box, gridlines, y labels and a few x labels
    function frame(container, points, max) {
        container.replaceChildren();
        const width = container.clientWidth;
        const height = container.clientHeight;
        const svg = el('svg', { width, height, viewBox: `0 0 ${width} ${height}`, 'aria-hidden': 'true', class: 'chart-animate' }, container);
        const plot = { x: PAD.left, y: PAD.top, w: width - PAD.left - PAD.right, h: height - PAD.top - PAD.bottom };
        const { top, ticks } = niceScale(max);
        const yOf = (v) => plot.y + plot.h - (v / top) * plot.h;

        for (const t of ticks) {
            const y = Math.round(yOf(t)) + 0.5;
            el('line', { x1: plot.x, x2: plot.x + plot.w, y1: y, y2: y, stroke: GRID, 'stroke-width': 1 }, svg);
            el('text', { x: plot.x - 8, y, 'text-anchor': 'end', 'dominant-baseline': 'middle', fill: INK, 'font-size': 11 }, svg)
                .textContent = axisMoney(t);
        }

        const slot = plot.w / points.length;
        const xOf = (i) => plot.x + slot * (i + 0.5);
        // First, middle and last labels only, so they never collide
        const labelled = new Set([0, Math.floor((points.length - 1) / 2), points.length - 1]);
        points.forEach((p, i) => {
            if (!labelled.has(i)) return;
            const anchor = i === 0 ? 'start' : i === points.length - 1 ? 'end' : 'middle';
            const x = anchor === 'start' ? plot.x : anchor === 'end' ? plot.x + plot.w : xOf(i);
            el('text', { x, y: height - 6, 'text-anchor': anchor, fill: INK, 'font-size': 11 }, svg).textContent = p.label;
        });
        return { svg, plot, slot, xOf, yOf };
    }

    function tooltip(container) {
        const tip = document.createElement('div');
        tip.className = 'pointer-events-none absolute z-10 hidden whitespace-nowrap rounded-md bg-stone-900 px-2.5 py-1.5 text-xs text-white shadow-lg';
        container.appendChild(tip);
        return {
            show(x, y, lines) {
                tip.replaceChildren(...lines.map((text, i) => {
                    const line = document.createElement('div');
                    line.textContent = text;
                    if (i === 0) line.className = 'text-stone-300';
                    return line;
                }));
                tip.classList.remove('hidden');
                // Keep it inside the box: flip to the left of the point near the right edge
                const left = x + 12 + tip.offsetWidth > container.clientWidth ? x - 12 - tip.offsetWidth : x + 12;
                tip.style.left = `${Math.max(0, left)}px`;
                tip.style.top = `${Math.max(0, y - tip.offsetHeight - 8)}px`;
            },
            hide() { tip.classList.add('hidden'); },
        };
    }

    // Bars: at most 24px wide, 2px apart, 4px rounded tops, square on the baseline
    function drawBars(container, points) {
        const { svg, plot, slot, xOf, yOf } = frame(container, points, Math.max(...points.map(p => p.raised)));
        const tip = tooltip(container);
        const barWidth = Math.max(1, Math.min(BAR_MAX, slot - GAP));
        const baseline = plot.y + plot.h;

        points.forEach((p, i) => {
            const x = xOf(i) - barWidth / 2;
            if (p.raised > 0) {
                const h = Math.max(baseline - yOf(p.raised), 2);
                const r = Math.min(RADIUS, barWidth / 2, h);
                el('path', {
                    class: 'bar', // grows in (static/css/motion.css)
                    style: `animation-delay: ${Math.min(i * 15, 300)}ms`,
                    fill: COLOUR,
                    d: `M${x},${baseline} V${baseline - h + r} Q${x},${baseline - h} ${x + r},${baseline - h}
                        H${x + barWidth - r} Q${x + barWidth},${baseline - h} ${x + barWidth},${baseline - h + r} V${baseline} Z`,
                }, svg);
            }
            // The hover target is the whole column, so short bars are easy to hit
            const hit = el('rect', { x: xOf(i) - slot / 2, y: plot.y, width: slot, height: plot.h, fill: 'transparent' }, svg);
            hit.addEventListener('mouseenter', () => {
                hit.setAttribute('fill', 'rgba(5, 150, 105, 0.06)');
                tip.show(xOf(i), yOf(p.raised), [p.label, money(p.raised),
                    p.donations === 1 ? '1 donation' : `${p.donations} donations`]);
            });
            hit.addEventListener('mouseleave', () => { hit.setAttribute('fill', 'transparent'); tip.hide(); });
        });
    }

    // Line: 2px, a 10% wash under it, a ringed dot on the latest point, and a crosshair on hover
    function drawLine(container, points) {
        const { svg, plot, xOf, yOf } = frame(container, points, Math.max(...points.map(p => p.cumulative)));
        const tip = tooltip(container);
        const coords = points.map((p, i) => [xOf(i), yOf(p.cumulative)]);
        const line = coords.map(([x, y], i) => `${i ? 'L' : 'M'}${x},${y}`).join(' ');
        const baseline = plot.y + plot.h;

        el('path', { d: `${line} L${coords.at(-1)[0]},${baseline} L${coords[0][0]},${baseline} Z`, fill: COLOUR, 'fill-opacity': 0.1, class: 'fade' }, svg);
        const crosshair = el('line', { y1: plot.y, y2: baseline, stroke: INK, 'stroke-width': 1, visibility: 'hidden' }, svg);
        el('path', { d: line, class: 'fade', fill: 'none', stroke: COLOUR, 'stroke-width': 2, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }, svg);
        const [lastX, lastY] = coords.at(-1);
        el('circle', { cx: lastX, cy: lastY, r: 4, fill: COLOUR, stroke: SURFACE, 'stroke-width': 2 }, svg);
        const focus = el('circle', { r: 4, fill: COLOUR, stroke: SURFACE, 'stroke-width': 2, visibility: 'hidden' }, svg);

        const hit = el('rect', { x: plot.x, y: plot.y, width: plot.w, height: plot.h, fill: 'transparent' }, svg);
        hit.addEventListener('mousemove', (e) => {
            const box = svg.getBoundingClientRect();
            const i = Math.max(0, Math.min(points.length - 1,
                Math.round((e.clientX - box.left - plot.x) / (plot.w / points.length) - 0.5)));
            const [x, y] = coords[i];
            crosshair.setAttribute('x1', x);
            crosshair.setAttribute('x2', x);
            crosshair.setAttribute('visibility', 'visible');
            focus.setAttribute('cx', x);
            focus.setAttribute('cy', y);
            focus.setAttribute('visibility', 'visible');
            tip.show(x, y, [points[i].label, `${money(points[i].cumulative)} in total`]);
        });
        hit.addEventListener('mouseleave', () => {
            crosshair.setAttribute('visibility', 'hidden');
            focus.setAttribute('visibility', 'hidden');
            tip.hide();
        });
    }

    // Starts on the range whose button the page marks as pressed (daily on the dashboard, monthly on Your giving)
    let range = section.querySelector('button[data-range][aria-pressed="true"]')?.dataset.range ?? 'daily';

    function render() {
        const points = readPoints(range);
        if (!points.length) return;
        drawBars(raisedChart, points);
        drawLine(cumulativeChart, points);
    }

    section.querySelectorAll('button[data-range]').forEach(button => {
        button.addEventListener('click', () => {
            range = button.dataset.range;
            section.querySelectorAll('button[data-range]').forEach(b =>
                b.setAttribute('aria-pressed', String(b === button)));
            section.querySelectorAll('table[data-timeline]').forEach(t =>
                t.classList.toggle('hidden', t.dataset.timeline !== range));
            section.querySelector('[data-unit]').textContent = range === 'daily' ? 'day' : 'month';
            render();
        });
    });

    let resizeTimer;
    window.addEventListener('resize', () => {
        clearTimeout(resizeTimer);
        resizeTimer = setTimeout(render, 100);
    });

    render();
})();
