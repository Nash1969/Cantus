  const findText = (root, pred) => root.findOne(n => n.type === 'TEXT' && pred(n.characters));
  const absAdd = (frame, node, x, y) => { frame.appendChild(node); if (frame.layoutMode && frame.layoutMode !== 'NONE') node.layoutPositioning = 'ABSOLUTE'; node.x = x; node.y = y; return node; };
  const sheet = (frame, title, build) => {
    const scrim = figma.createRectangle(); scrim.name = 'Scrim'; scrim.resize(frame.width, frame.height); scrim.fills = solid('000000', 0.32); absAdd(frame, scrim, 0, 0);
    const sh = al('VERTICAL', 'Bottom sheet', { paddingTop: 12, paddingBottom: 24, itemSpacing: 4, topLeftRadius: 28, topRightRadius: 28 }); sh.fills = solid(SHEET);
    absAdd(frame, sh, 0, 0); sh.resize(frame.width, 100); sh.primaryAxisSizingMode = 'AUTO'; sh.counterAxisSizingMode = 'FIXED';
    const h = figma.createRectangle(); h.name = 'Handle'; h.resize(32, 4); h.cornerRadius = 2; h.fills = solid(OUT, 0.4); const hw = al('HORIZONTAL', 'Handle row', { primaryAxisAlignItems: 'CENTER', paddingBottom: 8 }); hw.appendChild(h); sh.appendChild(hw); fill(hw);
    para(sh, title, 22, ON);
    build(sh);
    sh.y = frame.height - sh.height;
    return sh;
  };
  const azColumn = (frame, x, y, h, on) => {
    const col = al('VERTICAL', 'A–Z index', { itemSpacing: 0, counterAxisAlignItems: 'CENTER', primaryAxisAlignItems: 'SPACE_BETWEEN' }); col.primaryAxisSizingMode = 'FIXED'; col.resize(24, h);
    for (const c of '#ABCDEFGHIJKLMNOPQRSTUVWXYZ') {
      const b = al('HORIZONTAL', 'Letter ' + c, { primaryAxisAlignItems: 'CENTER', counterAxisAlignItems: 'CENTER', cornerRadius: 9 }); b.primaryAxisSizingMode = 'FIXED'; b.counterAxisSizingMode = 'FIXED'; b.resize(18, 15);
      if (c === on) b.fills = solid(PRIMARY);
      b.appendChild(txt(c, 'Medium', 10, c === on ? 'ffffff' : VAR)); col.appendChild(b);
    }
    return absAdd(frame, col, x, y);
  };
  const pill = (text, filled) => { const b = al('HORIZONTAL', text, { paddingLeft: 12, paddingRight: 14, itemSpacing: 6, counterAxisAlignItems: 'CENTER', cornerRadius: 20 }); b.fills = solid(filled ? TONAL : 'ffffff', filled ? 1 : 0); if (!filled) { b.strokes = solid(OUT); b.strokeWeight = 1; } b.appendChild(txt(text, 'Medium', 14, ON)); b.counterAxisSizingMode = 'FIXED'; b.resize(b.width, 36); return b; };
  const made = [];
  const finish = async (s) => { made.push(s.name); await makeDark(s); };

  // ---- 1 · Remove the Song info settings pages and Save lyrics into file (kept in 99 Archive, links removed) ----
  await step('archive', async () => {
    const arch = page.findOne(n => n.type === 'SECTION' && n.name.startsWith('99'));
    const gone = page.findAll(n => n.type === 'FRAME' && /^(08\.01 Metadata \/ Song info|08\.03 Metadata \/ Song info settings|06\.10 Playback \/ Save lyrics into file)/.test(n.name));
    const ids = new Set(gone.map(g => g.id));
    for (const n of page.findAll(k => 'reactions' in k && k.reactions && k.reactions.length)) {
      const keep = n.reactions.filter(r => !(r.actions || []).some(a => a && a.type === 'NODE' && ids.has(a.destinationId)));
      if (keep.length !== n.reactions.length) { const list = keep.map(r => { const o = Object.assign({}, r); delete o.action; return o; }); await n.setReactionsAsync(list); }
    }
    let ax = Math.max(0, ...arch.children.map(c => c.x + c.width)) + 120;
    for (const g of gone) {
      const lb = label(g.name);
      g.name = 'Removed Dec 2026 / ' + g.name; arch.appendChild(g); g.x = ax; g.y = 220;
      if (lb) { arch.appendChild(lb); await loadAll(lb); lb.characters = g.name; lb.name = 'Label / ' + g.name; lb.x = ax; lb.y = 120; }
      ax += 460;
    }
    arch.resizeWithoutConstraints(Math.max(arch.width, ax + 200), arch.height);
    out.push('archived ' + gone.length + ' frames, links to them removed');
  });

  // ---- 2 · Discography: Filter button + sheet (Artists) ----
  await step('artists filter', async () => {
    const s = await newScreen('03.01 Discography / Artists', '03.07 Discography / Artists filter');
    const t = findText(s, c => c === 'Discography'); const tb = t ? t.absoluteBoundingBox : null; const fb = s.absoluteBoundingBox;
    absAdd(s, pill('Filter', true), 300, tb ? tb.y - fb.y + 4 : 200);
    sheet(s, 'Artists: sort & filter', sh => {
      para(sh, 'SORT BY', 12, PRIMARY, 'SemiBold');
      chips(sh, ['Name A–Z', 'Name Z–A', 'Most songs', 'Least songs', 'Most played', 'Recently played', 'Recently added'], 'Name A–Z');
      para(sh, 'SHOW', 12, PRIMARY, 'SemiBold');
      chips(sh, ['All artists', 'Composers', 'Singers only', 'Has a photo', 'No photo', 'Has an About text', 'No About text'], 'All artists');
      para(sh, 'These choices apply to Artists only; Albums keep their own. Reset puts both back.', 12, OUT);
    });
    await finish(s);
  });
  // ---- 3 · Albums with the Filter button and the A–Z index ----
  await step('albums az', async () => {
    const s = await newScreen('03.02 Discography / Albums', '03.08 Discography / Albums A–Z');
    const t = findText(s, c => c === 'Discography'); const tb = t ? t.absoluteBoundingBox : null; const fb = s.absoluteBoundingBox;
    absAdd(s, pill('Filter', true), 300, tb ? tb.y - fb.y + 4 : 200);
    azColumn(s, s.width - 26, 300, 440, 'A');
    const big = al('HORIZONTAL', 'Letter bubble', { primaryAxisAlignItems: 'CENTER', counterAxisAlignItems: 'CENTER', cornerRadius: 40 }); big.fills = solid(PRIMARY); big.primaryAxisSizingMode = 'FIXED'; big.counterAxisSizingMode = 'FIXED'; big.resize(80, 80); big.appendChild(txt('A', 'Bold', 36, 'ffffff'));
    absAdd(s, big, s.width - 130, 330);
    for (const x of s.findAll(n => n.type === 'TEXT' && /of \d+ songs?$/.test(n.characters))) { await loadAll(x); x.characters = x.characters.replace(/^\d+ of (\d+) songs?$/, (m) => m); }
    await finish(s);
  });
  // ---- 4 · Playlist in A–Z order with the index ----
  await step('playlist az', async () => {
    const s = await newScreen('02.03 Playlists / Playlist details', '02.11 Playlists / Playlist A–Z');
    const row = al('HORIZONTAL', 'Order', { itemSpacing: 8 }); row.appendChild(pill('Playlist order', false)); row.appendChild(pill('A–Z', true));
    absAdd(s, row, 16, 312);
    azColumn(s, s.width - 26, 360, 380, 'K');
    await finish(s);
  });
  // ---- 5 · Album whose track list isn't checked yet ----
  await step('album unverified', async () => {
    const s = await newScreen('03.05 Discography / Album details', '03.09 Discography / Album (track list not checked)');
    const n = txt('2 songs on this phone • full track list not checked yet', 'Regular', 12, OUT); n.name = 'Unverified status';
    const anchor = findText(s, c => /of \d+ songs/.test(c) || /You have/.test(c));
    if (anchor && anchor.parent && anchor.parent.layoutMode && anchor.parent.layoutMode !== 'NONE') { anchor.parent.insertChild(0, n); }
    else absAdd(s, n, 20, 330);
    out.push('album: ' + (anchor ? 'placed by ' + anchor.characters.slice(0, 20) : 'placed absolutely'));
    await finish(s);
  });
  // ---- 6 · Player menu with the song's own background ----
  await step('player menu', async () => {
    const s = await newScreen('06.05 Playback / Player menu', '06.18 Playback / Player menu (background)');
    const t = findText(s, c => /artwork/i.test(c));
    if (t) {
      let rowNode = t; while (rowNode.parent && rowNode.parent.layoutMode !== 'VERTICAL') rowNode = rowNode.parent;
      const parent = rowNode.parent; const i = parent.children.indexOf(rowNode);
      for (const [k, label2] of [[1, 'Add a background for this song'], [2, "Remove this song's background"]]) {
        const c = rowNode.clone(); parent.insertChild(i + k, c); await loadAll(c);
        const ct = c.findOne(n => n.type === 'TEXT'); if (ct) ct.characters = label2;
      }
      out.push('player menu rows added after "' + t.characters + '"');
    } else { para(s, "Add a background for this song • Remove this song's background", 14, ON); out.push('player menu: no artwork row found, note added'); }
    await finish(s);
  });
  // ---- 7 · Find the right match: Refresh, what will change, failure message ----
  await step('find match', async () => {
    const s = await newScreen('08.04 Metadata / Find the right match', '08.17 Metadata / Find the right match (stable)');
    const it = findText(s, c => c === 'iTunes');
    if (it) { let chip = it.parent; const c = chip.clone(); chip.parent.appendChild(c); await loadAll(c); const ct = c.findOne(n => n.type === 'TEXT'); if (ct) ct.characters = 'Refresh'; }
    const use = findText(s, c => c === 'Use this match');
    const note = txt('Title → Athiradee\nMovie / album → Sivaji (Original Motion Picture Soundtrack)\nArtists → A.R. Rahman & Sayonara\nYour artwork, backgrounds and plays stay as they are. Automatic look-ups never replace your pick.', 'Regular', 12, VAR); note.name = 'What will change';
    note.textAutoResize = 'HEIGHT'; note.resize(360, note.height);
    if (use) { let b = use; while (b.parent && b.parent.layoutMode !== 'VERTICAL') b = b.parent; const p = b.parent; p.insertChild(p.children.indexOf(b), note); }
    else absAdd(s, note, 24, 700);
    out.push('find match: ' + (it ? 'refresh chip' : 'no chip row') + ', ' + (use ? 'preview above button' : 'preview placed'));
    await finish(s);
  });
  // ---- 8 · Source health → Song info tab ----
  await step('song info tab', async () => {
    const s = await newScreen('08.14 Metadata / Source health', '08.18 Metadata / Source health — Song info');
    const panel = al('VERTICAL', 'Song info tab', { paddingTop: 12, paddingBottom: 12, itemSpacing: 6 }); panel.fills = solid('fef7ff');
    absAdd(s, panel, 0, 150); panel.resize(s.width, 600); panel.primaryAxisSizingMode = 'FIXED'; panel.counterAxisSizingMode = 'FIXED';
    chips(panel, ['Sources', 'Song info', 'Log'], 'Song info');
    para(panel, '612 of 691 matched', 22, ON, 'SemiBold');
    const bar = figma.createRectangle(); bar.resize(372, 6); bar.cornerRadius = 3; bar.fills = solid(PRIMARY); const bw = al('HORIZONTAL', 'Progress', { paddingLeft: 20 }); bw.appendChild(bar); panel.appendChild(bw);
    para(panel, '3 picked by you • 9 need your review • 52 not found • 15 waiting', 13, VAR);
    para(panel, 'Background job: completed • last run 14 Dec, 2:40 AM (691 songs, 52 min)', 12, OUT);
    para(panel, 'Song info is looked up automatically when new songs arrive, then the job stops. Only cleaned titles, artists and lengths are sent (Apple iTunes India, then MusicBrainz).', 12, OUT);
    const r = al('HORIZONTAL', 'Buttons', { itemSpacing: 8, paddingLeft: 20 }); r.appendChild(pill('Try not-found again', false)); r.appendChild(pill('Match all again', false)); panel.appendChild(r);
    para(panel, 'NEEDS YOUR REVIEW • 9 SONGS', 12, PRIMARY, 'SemiBold');
    para(panel, 'Kaasumela — Kamal Hassan, Udit Narayan • Close, but not sure enough (64)   [Find match]', 14, ON);
    para(panel, 'Soppana Sundari — Yuvan Shankar Raja • Close, but not sure enough (61)   [Find match]', 14, ON);
    await finish(s);
  });
  report('Done.\n' + out.join('\n') + '\nNew: ' + made.join(', ') + '\nErrors: ' + errors.join('\n'));
