// The share card on Your giving (giving/index.html, #share-card): an image of the user's giver tier, drawn on a
// canvas, to download or share through the device's share sheet. 1200 × 630, the size social sites preview.
// The ring colours match static/css/tiers.css. The card never shows an amount given; the user chooses whether it
// shows their username and causes.
(function () {
    const dialog = document.getElementById('share-card');
    const open = document.getElementById('share-tier');
    if (!dialog || !open) return;

    const canvas = document.getElementById('share-card-canvas');
    const showName = document.getElementById('share-show-name');
    const showCauses = document.getElementById('share-show-causes');
    const shareButton = document.getElementById('share-card-share');
    const downloadButton = document.getElementById('share-card-download');

    const card = {
        tier: dialog.dataset.tier,            // e.g. GOLD
        label: dialog.dataset.label,          // e.g. Gold giver
        tagline: dialog.dataset.tagline,
        username: dialog.dataset.username,
        causes: (dialog.dataset.causes || '').split('|').filter(Boolean),
    };
    const ringName = card.label.replace(' giver', '');
    const FONT = 'ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif';
    const W = canvas.width, H = canvas.height;

    function ringPaint(ctx, cx, cy, r) {
        const linear = (from, to) => {
            const g = ctx.createLinearGradient(cx - r, cy - r, cx + r, cy + r);
            g.addColorStop(0, from);
            g.addColorStop(1, to);
            return g;
        };
        switch (card.tier) {
            case 'BRONZE': return linear('#e9a86a', '#b06d36');
            case 'SILVER': return linear('#dde3ea', '#8b97a5');
            case 'GOLD': return linear('#ffe58a', '#d9a400');
            default: {
                const g = ctx.createConicGradient(0, cx, cy);
                ['#a5d8ff', '#d0bfff', '#fcc2d7', '#ffe8a3', '#b2f2bb', '#a5d8ff']
                    .forEach((c, i, all) => g.addColorStop(i / (all.length - 1), c));
                return g;
            }
        }
    }

    // Splits text into lines no wider than width
    function wrap(ctx, text, width) {
        const lines = [];
        let line = '';
        for (const word of text.split(' ')) {
            const tryLine = line ? `${line} ${word}` : word;
            if (line && ctx.measureText(tryLine).width > width) {
                lines.push(line);
                line = word;
            } else {
                line = tryLine;
            }
        }
        if (line) lines.push(line);
        return lines;
    }

    // Who and what, as the card's last line: "alice supports Animals · Poverty", "alice", or "Supports …"
    function footerLine() {
        const name = showName && showName.checked ? card.username : null;
        const causes = showCauses && showCauses.checked && card.causes.length ? card.causes.join(' · ') : null;
        if (name && causes) return `${name} supports ${causes}`;
        if (causes) return `Supports ${causes}`;
        return name;
    }

    function draw() {
        const ctx = canvas.getContext('2d');

        // Background: the app's emerald, a little darker at the bottom right
        const bg = ctx.createLinearGradient(0, 0, W, H);
        bg.addColorStop(0, '#059669');
        bg.addColorStop(1, '#047857');
        ctx.fillStyle = bg;
        ctx.fillRect(0, 0, W, H);

        // The ring, as on the header badge, with the tier's name inside
        const cx = 300, cy = H / 2, r = 170;
        ctx.beginPath();
        ctx.arc(cx, cy, r, 0, Math.PI * 2);
        ctx.fillStyle = '#ecfdf5';
        ctx.fill();
        ctx.lineWidth = 30;
        ctx.strokeStyle = ringPaint(ctx, cx, cy, r);
        ctx.stroke();
        ctx.fillStyle = '#047857';
        ctx.font = `600 64px ${FONT}`;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(ringName, cx, cy);

        // The words: app name, tier, tagline, and who and what
        const x = 560, width = W - x - 70;
        ctx.textAlign = 'left';
        ctx.textBaseline = 'top';
        const blocks = [];
        blocks.push({ font: `600 26px ${FONT}`, color: '#a7f3d0', lines: ['PROJECT CHARITY'], gap: 28, lineHeight: 34 });
        blocks.push({ font: `700 76px ${FONT}`, color: '#ffffff', lines: [card.label], gap: 22, lineHeight: 84 });
        ctx.font = `italic 400 36px ${FONT}`;
        blocks.push({ font: ctx.font, color: '#ecfdf5', lines: wrap(ctx, card.tagline, width), gap: 30, lineHeight: 46 });
        const footer = footerLine();
        if (footer) {
            ctx.font = `500 28px ${FONT}`;
            blocks.push({ font: ctx.font, color: '#d1fae5', lines: wrap(ctx, footer, width).slice(0, 2), gap: 0, lineHeight: 38 });
        }

        // Centred down the card as a group
        const height = blocks.reduce((h, b) => h + b.lines.length * b.lineHeight + b.gap, 0);
        let y = (H - height) / 2;
        for (const b of blocks) {
            ctx.font = b.font;
            ctx.fillStyle = b.color;
            for (const line of b.lines) {
                ctx.fillText(line, x, y);
                y += b.lineHeight;
            }
            y += b.gap;
        }

        canvas.setAttribute('aria-label',
            [`Card: ${card.label}.`, card.tagline, footer ? `${footer}.` : null, 'Project Charity.'].filter(Boolean).join(' '));
    }

    const fileName = () => `project-charity-${ringName.toLowerCase()}-giver.png`;
    const shareText = () => `I'm a ${card.label} on Project Charity. ${card.tagline}`;
    const pngBlob = () => new Promise(resolve => canvas.toBlob(resolve, 'image/png'));

    downloadButton.addEventListener('click', async () => {
        const url = URL.createObjectURL(await pngBlob());
        const a = document.createElement('a');
        a.href = url;
        a.download = fileName();
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
    });

    // The device's share sheet, where it can share images (most phones; some desktop browsers)
    const canShareFiles = () => {
        try {
            return !!navigator.canShare && navigator.canShare({ files: [new File([''], 'x.png', { type: 'image/png' })] });
        } catch (e) {
            return false;
        }
    };
    if (canShareFiles()) {
        shareButton.hidden = false;
        shareButton.addEventListener('click', async () => {
            const file = new File([await pngBlob()], fileName(), { type: 'image/png' });
            try {
                await navigator.share({ files: [file], title: card.label, text: shareText() });
            } catch (e) {
                // Cancelled from the share sheet: nothing to do
            }
        });
    }

    [showName, showCauses].filter(Boolean).forEach(box => box.addEventListener('change', draw));

    open.addEventListener('click', async () => {
        dialog.showModal();
        if (document.fonts) await document.fonts.ready;
        draw();
    });
})();
