// "Your pies": the user's own pies, each with its donate box, and the editor for a new or existing pie.
// Used by the home page and the Pies page. Needs the markup from pies/fragments :: myPies, then /js/pie-chart.js
// and /js/page-utils.js loaded first. The page's own script must define afterPiesChange(), called (and awaited)
// after a donation, a save or a delete, to reload what it shows; it sets savedCharities and calls renderPies().

// PIE_COLOURS, MAX_SLICES, SVG_NS, totalOf, splitAmount, drawDonut and linkedDonut come from /js/pie-chart.js

// savedCharities: what the editor's dropdowns offer. knownCharities: those plus every charity in a pie
// (slices carry charityId and charityName), so names can be shown and an older pie, or a copy of someone
// else's, keeps its slices for charities that aren't saved.
let savedCharities = [];
let knownCharities = [];
let myPies = [];
// the pie being edited: { id, copiedFromPieId, slices: [{ charityId, percentage, colour }], highlight }
let editor = null;

const charityName = (id) => knownCharities.find(c => c.id === id)?.name ?? 'Unknown charity';
// The editor drops slices whose charity it doesn't know
function addSliceCharities(slices) {
    for (const s of slices) {
        if (!knownCharities.some(c => c.id === s.charityId)) {
            knownCharities.push({ id: s.charityId, name: s.charityName });
        }
    }
}
const apiMessage = (e, conflict) => e.data?.message || errorText(e, conflict);

// ----- Saved pies -----

function renderPies(pies) {
    myPies = pies;
    pies.forEach(p => addSliceCharities(p.slices));
    const list = $('pie-list');
    list.replaceChildren(...pies.map(pieCard));
    show('pie-empty', pies.length === 0 && !editor);
}

function pieCard(pie) {
    const slices = pie.slices.map((s, i) => ({
        charityId: s.charityId, name: s.charityName, percentage: s.percentage, colour: PIE_COLOURS[i],
    }));
    const needsUpdating = totalOf(slices) !== 100; // e.g. a charity in it deleted its account

    const card = document.createElement('div');
    card.className = 'flex flex-col gap-4 rounded-xl border border-stone-200 bg-white p-5 shadow-sm';

    const top = document.createElement('div');
    top.className = 'flex items-start gap-5';

    const chart = document.createElementNS(SVG_NS, 'svg');
    chart.setAttribute('viewBox', '0 0 42 42');
    chart.setAttribute('role', 'img');
    chart.setAttribute('class', 'h-24 w-24 shrink-0 -rotate-90');

    const info = document.createElement('div');
    info.className = 'min-w-0 flex-1';
    const name = document.createElement('h3');
    name.className = 'font-semibold';
    name.textContent = pie.name;
    const legend = document.createElement('ul');
    legend.className = 'mt-2 space-y-1 text-sm';

    const legendRows = slices.map((slice, i) => {
        const row = document.createElement('li');
        row.className = 'flex items-center gap-2 rounded px-1';
        const swatch = document.createElement('span');
        swatch.className = 'h-2.5 w-2.5 shrink-0 rounded-full';
        swatch.style.background = slice.colour;
        const label = document.createElement('span');
        label.className = 'min-w-0 flex-1 truncate';
        label.textContent = slice.name;
        const pct = document.createElement('span');
        pct.className = 'text-stone-500 tabular-nums';
        pct.textContent = `${slice.percentage}%`;
        row.append(swatch, label, pct);
        return row;
    });
    legend.append(...legendRows);
    linkedDonut(chart, slices, legendRows);

    const sharing = document.createElement('p');
    sharing.className = 'text-xs text-stone-500';
    if (pie.visibility === 'PUBLIC') {
        const link = document.createElement('a');
        link.href = `/pies/${pie.id}`;
        link.className = 'text-emerald-700 hover:underline';
        link.textContent = 'Shared publicly';
        const copies = pie.copyCount === 0 ? 'not copied yet'
            : pie.copyCount === 1 ? 'copied once' : `copied ${fmt(pie.copyCount)} times`;
        sharing.append(link, ` · ${copies}`);
    } else {
        sharing.textContent = 'Private';
    }

    info.append(name, sharing, legend);
    top.append(chart, info);
    card.append(top);

    if (needsUpdating) {
        const warning = document.createElement('p');
        warning.className = 'rounded-md bg-amber-50 px-3 py-2 text-sm text-amber-900';
        warning.textContent = '⚠ This pie no longer adds up to 100%, because a charity in it has left. Edit it to donate again.';
        card.append(warning);
    } else {
        card.append(pieDonateForm(pie, slices));
    }

    const actions = document.createElement('div');
    actions.className = 'flex gap-4 border-t border-stone-100 pt-3 text-sm';
    const edit = document.createElement('button');
    edit.className = 'text-stone-600 hover:text-stone-900';
    edit.textContent = 'Edit';
    edit.onclick = () => openEditor(pie);
    const remove = document.createElement('button');
    remove.className = 'text-stone-600 hover:text-red-700';
    remove.textContent = 'Delete';
    remove.onclick = () => deletePie(pie);
    actions.append(edit, remove);
    if (!needsUpdating) actions.prepend(scheduleLink(`pie:${pie.id}`, pie.name));
    card.append(actions);

    return card;
}

function pieDonateForm(pie, slices) {
    const form = document.createElement('form');

    const fields = document.createElement('div');
    fields.className = 'flex gap-2';
    const amount = document.createElement('input');
    amount.type = 'number';
    amount.min = '0.01';
    amount.max = '100';
    amount.step = '0.01';
    amount.required = true;
    amount.setAttribute('aria-label', `Pounds to donate through ${pie.name}`);
    amount.className = 'w-full rounded-md border border-stone-300 py-2 pr-3 text-sm';
    const button = document.createElement('button');
    button.className = 'shrink-0 rounded-md bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700';
    button.textContent = 'Donate via pie';
    fields.append(poundsField(amount, 'min-w-0 flex-1'), button);

    // Shows how the amount will be split as the user types
    const preview = document.createElement('p');
    preview.className = 'mt-2 min-h-5 text-xs text-stone-500 tabular-nums';
    amount.oninput = () => {
        const value = toPence(amount.value);
        if (!Number.isInteger(value) || value < 1) {
            preview.textContent = '';
            return;
        }
        const shares = splitAmount(value, slices.map(s => s.percentage));
        preview.textContent = slices
            .map((s, i) => shares[i] > 0 ? `${s.name} ${gbp(shares[i])}` : null)
            .filter(Boolean)
            .join(' · ');
    };

    form.append(fields, preview);
    form.onsubmit = async (ev) => {
        ev.preventDefault();
        button.disabled = true;
        try {
            const result = await api('POST', `/api/users/me/pies/${pie.id}/donations`, { amountPence: toPence(amount.value) });
            const count = result.donations.length;
            toast(`Donated ${gbp(result.amountPence)} across ${count} ${count === 1 ? 'charity' : 'charities'}`);
            await afterPiesChange();
        } catch (e) {
            toast(apiMessage(e, 'Not enough funds'), false);
            button.disabled = false;
        }
    };
    return form;
}

async function deletePie(pie) {
    if (!confirm(`Delete the pie "${pie.name}"? Your past donations stay in your history.`)) return;
    try {
        await api('DELETE', `/api/users/me/pies/${pie.id}`);
        if (editor?.id === pie.id) closeEditor();
        toast('Pie deleted');
        await afterPiesChange();
    } catch (e) { toast(apiMessage(e), false); }
}

// ----- Editor -----

// pie: one of your pies, to edit. draft: a new pie to start from, e.g. a copy of someone else's:
// { title, name, slices, copiedFromPieId, source, details }. Neither: a blank new pie.
function openEditor(pie = null, draft = null) {
    const start = pie ?? draft;
    editor = {
        id: pie?.id ?? null,
        copiedFromPieId: draft?.copiedFromPieId ?? null,
        // A suggested pie's charities, by id: { charityNumber, activities, tags, latestIncome } (renderPreview)
        details: draft?.details ?? null,
        slices: start
            ? start.slices
                .filter(s => knownCharities.some(c => c.id === s.charityId))
                .slice(0, MAX_SLICES)
                .map((s, i) => ({ charityId: s.charityId, percentage: s.percentage, colour: PIE_COLOURS[i] }))
            : [],
        highlight: null,
    };
    if (!start && savedCharities.length) {
        editor.slices.push({ charityId: savedCharities[0].id, percentage: 100, colour: PIE_COLOURS[0] });
    }
    $('pie-editor-title').textContent = pie ? `Edit "${pie.name}"` : draft?.title ?? 'New pie';
    $('pie-name').value = start?.name ?? '';
    $('pie-public').checked = pie?.visibility === 'PUBLIC';
    $('pie-editor-source').textContent = draft?.source ?? '';
    show('pie-editor-source', Boolean(draft?.source));
    show('pie-editor');
    show('new-pie', false);
    show('pie-empty', false);
    renderEditorRows();
    $('pie-editor').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    $('pie-name').focus();
}

function closeEditor() {
    editor = null;
    show('pie-editor', false);
    show('new-pie');
    show('pie-empty', $('pie-list').children.length === 0);
}

function renderEditorRows() {
    const rows = $('pie-editor-rows');
    rows.replaceChildren();
    editor.slices.forEach((slice, i) => {
        const row = document.createElement('li');
        row.className = 'flex items-center gap-3 rounded-lg p-2 transition-colors';
        row.addEventListener('mouseenter', () => setHighlight(i));
        row.addEventListener('mouseleave', () => setHighlight(null));

        const swatch = document.createElement('span');
        swatch.className = 'h-3 w-3 shrink-0 rounded-full';
        swatch.style.background = slice.colour;

        const select = document.createElement('select');
        select.className = 'w-40 min-w-0 rounded-md border border-stone-300 bg-white px-2 py-1.5 text-sm';
        select.setAttribute('aria-label', `Charity for slice ${i + 1}`);
        // Saved charities only, plus this slice's own charity if it isn't saved (e.g. unsaved since the pie was made)
        const options = savedCharities.some(c => c.id === slice.charityId)
            ? savedCharities
            : [{ id: slice.charityId, name: charityName(slice.charityId) }, ...savedCharities];
        for (const charity of options) {
            const option = document.createElement('option');
            option.value = charity.id;
            option.textContent = charity.name;
            option.selected = charity.id === slice.charityId;
            // A charity can only be in a pie once
            option.disabled = editor.slices.some((s, j) => j !== i && s.charityId === charity.id);
            select.append(option);
        }
        select.onchange = () => {
            slice.charityId = Number(select.value);
            renderEditorRows();
        };

        const range = document.createElement('input');
        range.type = 'range';
        range.min = '1';
        range.max = '100';
        range.value = slice.percentage;
        range.className = 'min-w-0 flex-1';
        range.style.accentColor = slice.colour;
        range.setAttribute('aria-label', `Percentage for ${charityName(slice.charityId)}`);

        const number = document.createElement('input');
        number.type = 'number';
        number.min = '1';
        number.max = '100';
        number.value = slice.percentage;
        number.dataset.slice = i;
        number.className = 'w-16 rounded-md border border-stone-300 px-2 py-1.5 text-right text-sm tabular-nums';
        number.setAttribute('aria-label', `Percentage for ${charityName(slice.charityId)}`);

        const percent = document.createElement('span');
        percent.className = 'text-sm text-stone-500';
        percent.textContent = '%';

        range.oninput = () => {
            slice.percentage = Number(range.value);
            number.value = range.value;
            updateEditor();
        };
        number.oninput = () => {
            const value = Number(number.value);
            if (!Number.isInteger(value) || value < 1 || value > 100) return; // wait for a usable number
            slice.percentage = value;
            range.value = value;
            updateEditor();
        };
        number.onblur = () => { number.value = slice.percentage; }; // undo anything left invalid

        const remove = document.createElement('button');
        remove.type = 'button';
        remove.className = 'rounded px-2 text-lg leading-none text-stone-400 hover:text-red-700';
        remove.textContent = '×';
        remove.setAttribute('aria-label', `Remove ${charityName(slice.charityId)}`);
        remove.onclick = () => {
            editor.slices.splice(i, 1);
            editor.highlight = null;
            renderEditorRows();
        };

        row.append(swatch, select, range, number, percent, remove);
        rows.append(row);
    });
    renderPreview();
    updateEditor();
}

// £1.2m, £850k: a charity's size at a glance
function compactPounds(pounds) {
    if (pounds >= 1e6) return `£${(pounds / 1e6).toLocaleString('en-GB', { maximumFractionDigits: 1 })}m`;
    if (pounds >= 1e3) return `£${Math.round(pounds / 1e3)}k`;
    return `£${pounds}`;
}

// A suggested pie's charities, each with what it does and a link to its page, in the editor's order. Charities
// the user picked themselves (other dropdown choices, + Add charity) have no details and aren't shown.
function renderPreview() {
    const list = $('pie-editor-preview-list');
    list.replaceChildren();
    const details = editor.details ?? {};
    editor.slices.forEach((slice, i) => {
        const d = details[slice.charityId];
        if (!d) return;
        const card = document.createElement('li');
        card.className = 'flex flex-col gap-2 rounded-lg border border-stone-200 p-3 text-sm transition-colors';
        card.dataset.slice = i;
        card.addEventListener('mouseenter', () => setHighlight(i));
        card.addEventListener('mouseleave', () => setHighlight(null));

        const head = document.createElement('div');
        head.className = 'flex items-start gap-2';
        const swatch = document.createElement('span');
        swatch.className = 'mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full';
        swatch.style.background = slice.colour;
        const link = document.createElement('a');
        link.href = `/charities/${d.charityNumber}`;
        link.target = '_blank';
        link.rel = 'noopener';
        link.className = 'font-medium text-stone-900 hover:text-emerald-700 hover:underline';
        link.textContent = `${charityName(slice.charityId)} ↗`;
        link.title = "Open the charity's page in a new tab";
        const share = document.createElement('span');
        share.className = 'preview-share ml-auto shrink-0 tabular-nums text-stone-500';
        share.textContent = `${slice.percentage}%`;
        head.append(swatch, link, share);
        card.append(head);

        const meta = document.createElement('div');
        meta.className = 'flex flex-wrap items-center gap-1.5 text-xs text-stone-500';
        if (d.latestIncome) {
            const income = document.createElement('span');
            income.textContent = `${compactPounds(d.latestIncome)} a year`;
            meta.append(income);
        }
        for (const tag of d.tags ?? []) {
            const chip = document.createElement('span');
            chip.className = 'rounded-full bg-stone-100 px-2 py-0.5 text-stone-600';
            chip.textContent = tag;
            meta.append(chip);
        }
        if (meta.children.length) card.append(meta);

        if (d.activities) {
            const about = document.createElement('p');
            about.className = 'line-clamp-3 text-stone-700';
            about.textContent = d.activities;
            card.append(about);
            if (d.activities.length > 160) {
                const more = document.createElement('button');
                more.type = 'button';
                more.className = 'self-start text-xs text-emerald-700 hover:underline';
                more.textContent = 'Show more';
                more.onclick = () => {
                    const open = about.classList.toggle('line-clamp-3') === false;
                    more.textContent = open ? 'Show less' : 'Show more';
                };
                card.append(more);
            }
        }

        const remove = document.createElement('button');
        remove.type = 'button';
        remove.className = 'mt-auto self-start text-xs text-stone-500 hover:text-red-700';
        remove.textContent = 'Remove from pie';
        remove.setAttribute('aria-label', `Remove ${charityName(slice.charityId)} from the pie`);
        remove.onclick = () => removeAndRebalance(i);
        card.append(remove);
        list.append(card);
    });
    show('pie-editor-preview', list.children.length > 0);
}

// Drops a slice and scales the rest back up to 100%, keeping their proportions (whole percents, largest remainder)
function removeAndRebalance(index) {
    editor.slices.splice(index, 1);
    editor.highlight = null;
    const total = totalOf(editor.slices);
    if (editor.slices.length && total > 0) {
        const exact = editor.slices.map(s => s.percentage * 100 / total);
        editor.slices.forEach((s, i) => { s.percentage = Math.max(1, Math.floor(exact[i])); });
        const byRemainder = exact.map((x, i) => i).sort((a, b) => (exact[b] % 1) - (exact[a] % 1));
        for (let k = 0; totalOf(editor.slices) < 100; k = (k + 1) % byRemainder.length) {
            editor.slices[byRemainder[k]].percentage++;
        }
    }
    renderEditorRows();
}

function setHighlight(index) {
    if (!editor) return;
    editor.highlight = index;
    [...$('pie-editor-rows').children].forEach((row, i) => row.classList.toggle('bg-stone-100', i === index));
    [...$('pie-editor-preview-list').children].forEach(card =>
        card.classList.toggle('bg-stone-100', Number(card.dataset.slice) === index));
    drawEditorChart();
}

function drawEditorChart() {
    drawDonut($('pie-editor-chart'),
        editor.slices.map(s => ({ ...s, name: charityName(s.charityId) })),
        {
            highlight: editor.highlight,
            onHover: setHighlight,
            onClick: (i) => document.querySelector(`#pie-editor-rows input[data-slice="${i}"]`)?.focus(),
        });
}

// Redraws the chart and works out whether the pie can be saved
function updateEditor() {
    const total = totalOf(editor.slices);
    const named = $('pie-name').value.trim().length > 0;
    drawEditorChart();
    // The preview's shares follow the sliders, which don't re-render it
    for (const card of $('pie-editor-preview-list').children) {
        card.querySelector('.preview-share').textContent = `${editor.slices[Number(card.dataset.slice)].percentage}%`;
    }

    $('pie-editor-total').textContent = `${total}%`;
    const status = $('pie-editor-status');
    status.className = 'mt-3 text-sm';
    if (!editor.slices.length) {
        status.textContent = 'Add a charity to start';
        status.classList.add('text-stone-500');
    } else if (total < 100) {
        status.textContent = `${100 - total}% left to assign`;
        status.classList.add('text-stone-600');
    } else if (total > 100) {
        status.textContent = `${total - 100}% too much: lower a slice`;
        status.classList.add('text-red-700');
    } else {
        status.textContent = named ? '✓ Ready to save' : '✓ Adds up. Now give it a name';
        status.classList.add('text-emerald-700');
    }

    const unusedSaved = savedCharities.some(c => !editor.slices.some(s => s.charityId === c.id));
    $('pie-add-slice').disabled = editor.slices.length >= MAX_SLICES || !unusedSaved;
    $('pie-add-slice').title = editor.slices.length >= MAX_SLICES ? `A pie can have at most ${MAX_SLICES} charities` : '';
    $('pie-split-evenly').disabled = editor.slices.length === 0;
    $('pie-save').disabled = total !== 100 || !named || !editor.slices.length;
    show('pie-editor-no-charities', savedCharities.length === 0);
}

$('new-pie').onclick = () => {
    if ($('pie-generator')) show('pie-generator', false);
    openEditor();
};

// ----- Suggested pies (experimental; the form is only on the page while the generator is on) -----

if ($('pie-generator')) {
    $('describe-pie').onclick = () => {
        if (editor) closeEditor();
        show('pie-generator');
        $('pie-generator-text').focus();
    };
    $('pie-generator-cancel').onclick = () => show('pie-generator', false);
    $('pie-generator').onsubmit = async (ev) => {
        ev.preventDefault();
        const description = $('pie-generator-text').value.trim();
        if (description.length < 20) {
            toast('Say a little more: at least 20 characters', false);
            return;
        }
        const submit = $('pie-generator-submit');
        submit.disabled = true;
        submit.textContent = 'Thinking…';
        try {
            const draft = await api('POST', '/api/users/me/pies/generate', { description });
            const taken = myPies.some(p => p.name.toLowerCase() === draft.name.toLowerCase());
            addSliceCharities(draft.slices);
            show('pie-generator', false);
            openEditor(null, {
                title: 'Suggested pie',
                name: taken ? `${draft.name} (suggested)`.slice(0, 50) : draft.name,
                slices: draft.slices,
                details: Object.fromEntries(draft.slices.map(s => [s.charityId, s])),
                source: 'Suggested from your description (experimental). Check the charities and change anything before you save.',
            });
        } catch (e) {
            toast(apiMessage(e), false);
        } finally {
            submit.disabled = false;
            submit.textContent = 'Suggest a pie';
        }
    };
}
$('pie-cancel').onclick = closeEditor;
$('pie-name').oninput = () => updateEditor();

$('pie-add-slice').onclick = () => {
    const unused = savedCharities.find(c => !editor.slices.some(s => s.charityId === c.id));
    if (!unused) return;
    const remaining = 100 - totalOf(editor.slices);
    editor.slices.push({
        charityId: unused.id,
        percentage: remaining > 0 ? remaining : 1,
        colour: PIE_COLOURS.find(c => !editor.slices.some(s => s.colour === c)),
    });
    renderEditorRows();
};

// Whole percentages can't split 100 evenly between e.g. 6 charities, so the spare percentage points are spread round
// the ring rather than given to the first slices: each boundary lands on the nearest whole percent below
// where an exact split would put it (k × 100 / n). With 6 slices that's 16, 17, 17, 16, 17, 17, which still
// splits exactly in half, top to bottom, like a real even split.
$('pie-split-evenly').onclick = () => {
    const n = editor.slices.length;
    const boundary = (k) => Math.floor(k * 100 / n);
    editor.slices.forEach((slice, i) => { slice.percentage = boundary(i + 1) - boundary(i); });
    renderEditorRows();
};

$('pie-editor').onsubmit = async (ev) => {
    ev.preventDefault();
    if ($('pie-save').disabled) return;
    const body = {
        name: $('pie-name').value.trim(),
        slices: editor.slices.map(s => ({ charityId: s.charityId, percentage: s.percentage })),
        visibility: $('pie-public').checked ? 'PUBLIC' : 'PRIVATE',
    };
    if (!editor.id && editor.copiedFromPieId) {
        body.copiedFromPieId = editor.copiedFromPieId;
    }
    try {
        if (editor.id) {
            await api('PUT', `/api/users/me/pies/${editor.id}`, body);
        } else {
            await api('POST', '/api/users/me/pies', body);
        }
        toast('Pie saved');
        closeEditor();
        await afterPiesChange();
    } catch (e) { toast(apiMessage(e, 'You already have a pie with that name'), false); }
};

// ----- Drafts -----

// A link like /pies?draft=pie:5 (the "Copy to my pies" button, pies/fragments :: card) opens the editor already
// filled in; /?draft=pie:5 still works on the home page. Call it once the user's pies have loaded, for user accounts
// only. Nothing is saved until the user presses Save. Future kinds of draft (e.g. curated pies) go in the switch.
async function openDraft(spec) {
    const [kind, id] = spec.split(':');
    switch (kind) {
        case 'pie': {
            if (!/^\d+$/.test(id ?? '')) return;
            let pie;
            try {
                pie = await api('GET', `/api/pies/${id}`);
            } catch (e) {
                toast(e.status === 404 ? "That pie isn't available any more" : errorText(e), false);
                return;
            }
            if (pie.mine) {
                toast('That pie is already yours');
                return;
            }
            const owner = pie.ownerName ?? 'Project Charity';
            const taken = myPies.some(p => p.name.toLowerCase() === pie.name.toLowerCase());
            addSliceCharities(pie.slices);
            openEditor(null, {
                title: `Copy "${pie.name}"`,
                name: taken ? `${pie.name} (${owner})`.slice(0, 50) : pie.name,
                slices: pie.slices,
                copiedFromPieId: pie.id,
                source: `Copied from ${owner}'s pie. Change anything you like: their pie won't be affected.`,
            });
            break;
        }
    }
}
