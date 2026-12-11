// Advanced search (templates/discover/search.html): the "Filter, e.g. Leeds" box narrows the Location dropdown
// and suggests up to 8 matching areas under the box (our own list, so every browser behaves the same).
// Safari ignores hidden <option>s, so the dropdown is rebuilt from a copy saved on load.
// "Anywhere" and the selected area are always kept, so narrowing never changes what gets searched;
// only picking a suggestion, or text that exactly matches an area, selects it.
(() => {
    const MAX_SUGGESTIONS = 8;

    const filter = document.getElementById('area-filter');
    const select = document.getElementById('area');
    const list = document.getElementById('area-suggestions');
    if (!filter || !select || !list) return;

    const saved = [...select.children].map(child => child.cloneNode(true));
    const areas = saved.flatMap(child => child.tagName === 'OPTGROUP' ? [...child.children] : [])
        .map(option => option.value);
    let active = -1;

    const options = () => [...list.querySelectorAll('[role=option]')];

    // Rebuild the dropdown with only the areas containing the filter text
    function narrow() {
        const text = filter.value.trim().toLowerCase();
        const match = areas.find(area => area.toLowerCase() === text);
        const selected = match ?? select.value;
        const keep = option => option.value === selected || option.textContent.toLowerCase().includes(text);

        const children = [];
        saved.forEach(child => {
            if (child.tagName === 'OPTION') {
                children.push(child.cloneNode(true));
                return;
            }
            const kept = [...child.children].filter(keep);
            if (kept.length === 0) return;
            const group = child.cloneNode(false);
            group.append(...kept.map(option => option.cloneNode(true)));
            children.push(group);
        });

        select.replaceChildren(...children);
        select.value = selected;
    }

    function close() {
        list.classList.add('hidden');
        list.replaceChildren();
        filter.setAttribute('aria-expanded', 'false');
        filter.removeAttribute('aria-activedescendant');
        active = -1;
    }

    function suggest() {
        const text = filter.value.trim().toLowerCase();
        if (!text) {
            close();
            return;
        }
        const matches = areas.filter(area => area.toLowerCase().includes(text)).slice(0, MAX_SUGGESTIONS);
        if (!matches.length) {
            const li = document.createElement('li');
            li.className = 'px-3 py-2 text-stone-500';
            li.textContent = 'No matching areas';
            list.replaceChildren(li);
        } else {
            list.replaceChildren(...matches.map((area, i) => {
                const li = document.createElement('li');
                li.id = `area-suggestion-${i}`;
                li.setAttribute('role', 'option');
                li.className = 'cursor-pointer px-3 py-2 hover:bg-stone-50 aria-selected:bg-emerald-50';
                li.textContent = area;
                li.addEventListener('click', () => pick(area));
                return li;
            }));
        }
        list.classList.remove('hidden');
        filter.setAttribute('aria-expanded', 'true');
        filter.removeAttribute('aria-activedescendant');
        active = -1;
    }

    // Fill the box with the area's name; narrow() then selects it, as the text is an exact match
    function pick(area) {
        filter.value = area;
        narrow();
        close();
    }

    function highlight(index) {
        const all = options();
        if (!all.length) return;
        active = (index + all.length) % all.length;
        all.forEach((option, i) => option.setAttribute('aria-selected', String(i === active)));
        filter.setAttribute('aria-activedescendant', all[active].id);
        all[active].scrollIntoView({ block: 'nearest' });
    }

    filter.addEventListener('input', () => {
        narrow();
        suggest();
    });

    filter.addEventListener('keydown', e => {
        if (e.key === 'ArrowDown') {
            e.preventDefault();
            highlight(active + 1);
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            highlight(active - 1);
        } else if (e.key === 'Enter' && active >= 0) {
            // Enter picks the highlighted suggestion instead of submitting the search
            e.preventDefault();
            pick(options()[active].textContent);
        } else if (e.key === 'Escape') {
            close();
        }
    });

    document.addEventListener('click', e => {
        if (e.target !== filter && !list.contains(e.target)) close();
    });
})();
