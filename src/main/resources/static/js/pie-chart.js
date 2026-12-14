// Pie charts shared by the home page and the /pies pages. A plain script: it adds the globals below.

// Slice colours: a palette checked for colour blindness, given out in this order
const PIE_COLOURS = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17', '#6a4ce2', '#ec4647'];
const UNASSIGNED_COLOUR = '#e7e5e4';
const MAX_SLICES = PIE_COLOURS.length; // same limit as PieService.MAX_SLICES
const SVG_NS = 'http://www.w3.org/2000/svg';

const totalOf = (slices) => slices.reduce((sum, s) => sum + s.percentage, 0);

// Same rule as PieService.split: round each share down, leftover pence go to the largest slice (amounts are in pence)
function splitAmount(amount, percentages) {
    const shares = percentages.map(p => Math.floor(amount * p / 100));
    const largest = percentages.indexOf(Math.max(...percentages));
    shares[largest] += amount - shares.reduce((a, b) => a + b, 0);
    return shares;
}

// The ring, in the 42x42 viewBox: centre, and inner and outer radius (a highlighted slice is a little wider).
// The SVG is turned -90deg with CSS, so angle 0 is 12 o'clock and slices go clockwise.
const DONUT = { centre: 21, inner: 12.9, outer: 18.9, innerHighlighted: 12.15, outerHighlighted: 19.65, gap: 0.8 };

// One slice as a filled shape, from angle a0 to a1 (radians). Its two ends are straight lines parallel to the
// boundary they face, half a gap away from it, so the gap between two slices is the same width all the way
// across the ring and centred on the boundary. (Ends cut along the radius would make wedge-shaped gaps.)
function slicePath(a0, a1, inner, outer, halfGap) {
    const { centre } = DONUT;
    const point = (r, a) => `${(centre + r * Math.cos(a)).toFixed(3)} ${(centre + r * Math.sin(a)).toFixed(3)}`;
    // How far round the circle of radius r the end sits, to be halfGap from the boundary. Capped at half
    // the slice, so a tiny slice narrows to a point instead of turning inside out.
    const inset = (r) => Math.min(Math.asin(Math.min(halfGap / r, 1)), (a1 - a0) / 2);
    const o0 = a0 + inset(outer), o1 = a1 - inset(outer);
    const i0 = a0 + inset(inner), i1 = a1 - inset(inner);
    const large = (from, to) => (to - from > Math.PI ? 1 : 0);
    return `M ${point(outer, o0)} A ${outer} ${outer} 0 ${large(o0, o1)} 1 ${point(outer, o1)}`
        + ` L ${point(inner, i1)} A ${inner} ${inner} 0 ${large(i0, i1)} 0 ${point(inner, i0)} Z`;
}

// A whole ring, for a pie with a single slice: two circles, the inner one cut out
function ringPath(inner, outer) {
    const { centre } = DONUT;
    const circle = (r) => `M ${centre + r} ${centre} A ${r} ${r} 0 1 1 ${centre - r} ${centre} A ${r} ${r} 0 1 1 ${centre + r} ${centre} Z`;
    return `${circle(outer)} ${circle(inner)}`;
}

// Draws a donut: one shape per slice, with an even gap between slices.
// slices: [{ name, percentage, colour }]. Anything short of 100% shows as a grey "Unassigned" slice.
function drawDonut(svg, slices, { highlight = null, onHover = null, onClick = null } = {}) {
    svg.replaceChildren();
    svg.classList.add('pie-animate'); // fades in once: the svg itself is kept across redraws (static/css/motion.css)
    const total = totalOf(slices);
    const parts = slices.map((s, index) => ({ ...s, index }));
    if (total < 100) {
        parts.push({ name: 'Unassigned', percentage: 100 - total, colour: UNASSIGNED_COLOUR, index: null });
    }
    const scale = total > 100 ? 100 / total : 1; // over 100%: still draw a whole ring, in proportion

    let offset = 0;
    for (const part of parts) {
        const length = part.percentage * scale;
        const isSlice = part.index !== null;
        const highlighted = isSlice && highlight === part.index;
        const inner = highlighted ? DONUT.innerHighlighted : DONUT.inner;
        const outer = highlighted ? DONUT.outerHighlighted : DONUT.outer;
        const a0 = (offset / 100) * 2 * Math.PI;
        const a1 = ((offset + length) / 100) * 2 * Math.PI;

        const shape = document.createElementNS(SVG_NS, 'path');
        shape.setAttribute('d', parts.length === 1 ? ringPath(inner, outer) : slicePath(a0, a1, inner, outer, DONUT.gap / 2));
        shape.setAttribute('fill', part.colour);
        shape.setAttribute('fill-rule', 'evenodd'); // cuts the middle out of a single-slice ring
        shape.style.transition = 'opacity 120ms';
        if (highlight !== null && highlight !== part.index) {
            shape.style.opacity = 0.35;
        }
        if (isSlice && onHover) {
            shape.addEventListener('mouseenter', () => onHover(part.index));
            shape.addEventListener('mouseleave', () => onHover(null));
        }
        if (isSlice && onClick) {
            shape.style.cursor = 'pointer';
            shape.addEventListener('click', () => onClick(part.index));
        }
        const title = document.createElementNS(SVG_NS, 'title');
        title.textContent = `${part.name} · ${part.percentage}%`;
        shape.append(title);
        svg.append(shape);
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
