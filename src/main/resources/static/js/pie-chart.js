// Pie charts shared by the home page and the /pies pages. A plain script: it adds the globals below.

// Slice colours: a palette checked for colour blindness, given out in this order
const PIE_COLOURS = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17', '#6a4ce2', '#ec4647'];
const UNASSIGNED_COLOUR = '#e7e5e4';
const MAX_SLICES = PIE_COLOURS.length; // same limit as PieService.MAX_SLICES
const SVG_NS = 'http://www.w3.org/2000/svg';

const totalOf = (slices) => slices.reduce((sum, s) => sum + s.percentage, 0);

// Same rule as PieService.split: round each share down, leftover points go to the largest slice
function splitAmount(amount, percentages) {
    const shares = percentages.map(p => Math.floor(amount * p / 100));
    const largest = percentages.indexOf(Math.max(...percentages));
    shares[largest] += amount - shares.reduce((a, b) => a + b, 0);
    return shares;
}

// Draws a donut: one circle per slice, each dashed so only its share of the ring shows.
// slices: [{ name, percentage, colour }]. Anything short of 100% shows as a grey "Unassigned" slice.
function drawDonut(svg, slices, { highlight = null, onHover = null, onClick = null } = {}) {
    svg.replaceChildren();
    const total = totalOf(slices);
    const parts = slices.map((s, index) => ({ ...s, index }));
    if (total < 100) {
        parts.push({ name: 'Unassigned', percentage: 100 - total, colour: UNASSIGNED_COLOUR, index: null });
    }
    const scale = total > 100 ? 100 / total : 1; // over 100%: still draw a whole ring, in proportion
    const gap = parts.length > 1 ? 0.8 : 0;

    let offset = 0;
    for (const part of parts) {
        const length = part.percentage * scale;
        const isSlice = part.index !== null;
        const circle = document.createElementNS(SVG_NS, 'circle');
        circle.setAttribute('cx', 21);
        circle.setAttribute('cy', 21);
        circle.setAttribute('r', 15.9);
        circle.setAttribute('pathLength', 100);
        circle.setAttribute('fill', 'none');
        circle.setAttribute('stroke', part.colour);
        circle.setAttribute('stroke-width', isSlice && highlight === part.index ? 7.5 : 6);
        circle.setAttribute('stroke-dasharray', `${Math.max(length - gap, 0.01)} ${100 - length + gap}`);
        circle.setAttribute('stroke-dashoffset', -offset);
        circle.style.transition = 'opacity 120ms, stroke-width 120ms';
        if (highlight !== null && highlight !== part.index) {
            circle.style.opacity = 0.35;
        }
        if (isSlice && onHover) {
            circle.addEventListener('mouseenter', () => onHover(part.index));
            circle.addEventListener('mouseleave', () => onHover(null));
        }
        if (isSlice && onClick) {
            circle.style.cursor = 'pointer';
            circle.addEventListener('click', () => onClick(part.index));
        }
        const title = document.createElementNS(SVG_NS, 'title');
        title.textContent = `${part.name} · ${part.percentage}%`;
        circle.append(title);
        svg.append(circle);
        offset += length;
    }
    svg.setAttribute('aria-label', slices.length
        ? 'Pie chart: ' + slices.map(s => `${s.name} ${s.percentage}%`).join(', ')
        : 'Empty pie chart');
}

// Draws a saved pie's donut and links it to its legend: hovering a slice or a legend row highlights both.
// legendRows: one element per slice, in the same order.
function linkedDonut(svg, slices, legendRows) {
    function highlight(index) {
        drawDonut(svg, slices, { highlight: index, onHover: highlight });
        legendRows.forEach((row, i) => row.classList.toggle('bg-stone-100', i === index));
    }
    legendRows.forEach((row, i) => {
        row.addEventListener('mouseenter', () => highlight(i));
        row.addEventListener('mouseleave', () => highlight(null));
    });
    highlight(null);
}
