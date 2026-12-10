// The nav bar's charity search (templates/fragments/nav.html): results drop down as you type.
// Waits for a pause in typing and cancels stale requests, since each search can call the Charity Commission API.
(() => {
    const MIN_LENGTH = 2;
    const DELAY_MS = 300;

    const input = document.getElementById('nav-search');
    const list = document.getElementById('nav-search-results');
    if (!input || !list) return;

    let timer = null;
    let controller = null;
    let active = -1;

    const links = () => [...list.querySelectorAll('a')];

    function close() {
        list.classList.add('hidden');
        list.replaceChildren();
        input.setAttribute('aria-expanded', 'false');
        input.removeAttribute('aria-activedescendant');
        active = -1;
    }

    function showNote(text) {
        const li = document.createElement('li');
        li.className = 'px-3 py-2 text-stone-500';
        li.textContent = text;
        list.replaceChildren(li);
        list.classList.remove('hidden');
        input.setAttribute('aria-expanded', 'true');
        active = -1;
    }

    function showResults(results) {
        if (!results.length) {
            showNote('No matching charities.');
            return;
        }
        list.replaceChildren(...results.map((result, i) => {
            const li = document.createElement('li');
            li.setAttribute('role', 'presentation');
            const a = document.createElement('a');
            a.id = `nav-search-result-${i}`;
            a.setAttribute('role', 'option');
            a.href = `/charities/${result.registeredNumber}`;
            a.className = 'flex items-baseline justify-between gap-3 px-3 py-2 hover:bg-stone-50 aria-selected:bg-emerald-50';
            const name = document.createElement('span');
            name.textContent = result.name;
            const number = document.createElement('span');
            number.className = 'text-xs text-stone-400 tabular-nums';
            number.textContent = result.registeredNumber;
            a.append(name, number);
            li.append(a);
            return li;
        }));
        list.classList.remove('hidden');
        input.setAttribute('aria-expanded', 'true');
        active = -1;
    }

    function highlight(index) {
        const all = links();
        if (!all.length) return;
        active = (index + all.length) % all.length;
        all.forEach((a, i) => a.setAttribute('aria-selected', String(i === active)));
        input.setAttribute('aria-activedescendant', all[active].id);
        all[active].scrollIntoView({ block: 'nearest' });
    }

    async function search(query) {
        controller?.abort();
        controller = new AbortController();
        showNote('Searching…');
        try {
            const res = await fetch(`/api/charities/search?q=${encodeURIComponent(query)}`,
                { headers: { Accept: 'application/json' }, signal: controller.signal });
            if (!res.ok) throw new Error(res.status);
            showResults(await res.json());
        } catch (e) {
            if (e.name !== 'AbortError') showNote('Search is unavailable right now.');
        }
    }

    input.addEventListener('input', () => {
        clearTimeout(timer);
        const query = input.value.trim();
        if (query.length < MIN_LENGTH) {
            controller?.abort();
            close();
            return;
        }
        timer = setTimeout(() => search(query), DELAY_MS);
    });

    input.addEventListener('keydown', e => {
        if (e.key === 'ArrowDown') {
            e.preventDefault();
            highlight(active + 1);
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            highlight(active - 1);
        } else if (e.key === 'Escape') {
            close();
        }
    });

    // Enter opens the highlighted result, or the first one
    input.form.addEventListener('submit', e => {
        e.preventDefault();
        const target = links()[Math.max(active, 0)];
        if (target) window.location.href = target.href;
    });

    document.addEventListener('click', e => {
        if (!input.form.contains(e.target)) close();
    });
})();
