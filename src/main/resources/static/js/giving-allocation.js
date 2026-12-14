// The "Where it went" donut on the Your giving page (templates/giving/index.html). Needs /js/pie-chart.js first.
// The data is the legend itself: one list per view (by charity, by cause), li[data-percentage] rows, largest first.
// The buttons switch views; hovering a slice or a legend row highlights both (linkedDonut).
(() => {
    const section = document.getElementById('allocation');
    if (!section) return;
    const svg = section.querySelector('svg.allocation-chart');
    const buttons = [...section.querySelectorAll('button[data-view]')];

    function show(view) {
        buttons.forEach(b => b.setAttribute('aria-pressed', b.dataset.view === view));
        section.querySelectorAll('ul[data-view]').forEach(list => list.classList.toggle('hidden', list.dataset.view !== view));
        section.querySelectorAll('[data-view-note]').forEach(note => note.classList.toggle('hidden', note.dataset.viewNote !== view));

        // Fresh copies of the rows, so the hover listeners from an earlier visit to this view don't pile up
        const rows = [...section.querySelectorAll(`ul[data-view="${view}"] li[data-percentage]`)].map(row => {
            const copy = row.cloneNode(true);
            row.replaceWith(copy);
            return copy;
        });
        let next = 0;
        const slices = rows.map(row => ({
            name: row.dataset.label,
            percentage: Number(row.dataset.percentage),
            // "Other" and "Not classified" are grey, so the colours stay for real charities and causes
            colour: row.dataset.muted === 'true' ? UNASSIGNED_COLOUR : PIE_COLOURS[next++ % PIE_COLOURS.length],
        }));
        rows.forEach((row, i) => { row.querySelector('.swatch').style.background = slices[i].colour; });
        linkedDonut(svg, slices, rows);
    }

    buttons.forEach(b => b.addEventListener('click', () => show(b.dataset.view)));
    show(buttons.find(b => b.getAttribute('aria-pressed') === 'true')?.dataset.view ?? 'charity');
})();
