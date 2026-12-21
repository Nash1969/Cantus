  // ===== Cantus Figma update · 21 Dec 2026 (device fix round). Paste after helpers.js. =====
  const findText = (root, pred) => root.findOne(n => n.type === 'TEXT' && pred(n.characters));
  const absAdd = (frame, node, x, y) => { frame.appendChild(node); if (frame.layoutMode && frame.layoutMode !== 'NONE') node.layoutPositioning = 'ABSOLUTE'; node.x = x; node.y = y; return node; };
  const scrim = (frame) => { const r = figma.createRectangle(); r.name = 'Scrim'; r.resize(frame.width, frame.height); r.fills = solid('000000', 0.32); absAdd(frame, r, 0, 0); return r; };
  const sheet = (frame, title, build) => {
    scrim(frame);
    const sh = al('VERTICAL', 'Bottom sheet', { paddingTop: 12, paddingBottom: 24, itemSpacing: 4, topLeftRadius: 28, topRightRadius: 28 }); sh.fills = solid(SHEET);
    absAdd(frame, sh, 0, 0); sh.resize(frame.width, 100); sh.primaryAxisSizingMode = 'AUTO'; sh.counterAxisSizingMode = 'FIXED';
    const h = figma.createRectangle(); h.name = 'Handle'; h.resize(32, 4); h.cornerRadius = 2; h.fills = solid(OUT, 0.4); const hw = al('HORIZONTAL', 'Handle row', { primaryAxisAlignItems: 'CENTER', paddingBottom: 8 }); hw.appendChild(h); sh.appendChild(hw); fill(hw);
    if (title) para(sh, title, 20, ON);
    build(sh);
    sh.y = frame.height - sh.height;
    return sh;
  };
  const dialog = (frame, title, build) => {
    scrim(frame);
    const d = al('VERTICAL', 'Dialog', { paddingTop: 24, paddingBottom: 20, paddingLeft: 4, paddingRight: 4, itemSpacing: 8, cornerRadius: 28 }); d.fills = solid('ece6f0');
    absAdd(frame, d, 24, 0); d.resize(frame.width - 48, 100); d.primaryAxisSizingMode = 'AUTO'; d.counterAxisSizingMode = 'FIXED';
    para(d, title, 22, ON);
    build(d);
    d.y = Math.round((frame.height - d.height) / 2);
    return d;
  };
  const row = (parent, text, sub, color) => { const r = al('VERTICAL', text, { paddingLeft: 24, paddingRight: 24, paddingTop: 12, paddingBottom: 12, itemSpacing: 2 }); parent.appendChild(r); fill(r); r.appendChild(txt(text, 'Regular', 16, color || ON)); if (sub) r.appendChild(txt(sub, 'Regular', 13, VAR)); return r; };
  const radio = (parent, text, on, enabled) => { const r = al('HORIZONTAL', text, { paddingLeft: 24, paddingRight: 24, paddingTop: 10, paddingBottom: 10, itemSpacing: 16, counterAxisAlignItems: 'CENTER' }); parent.appendChild(r); fill(r);
    const c = figma.createEllipse(); c.name = on ? 'Radio on' : 'Radio off'; c.resize(20, 20); c.fills = on ? solid(PRIMARY) : []; c.strokes = solid(on ? PRIMARY : (enabled === false ? 'cac4d0' : VAR)); c.strokeWeight = 2; r.appendChild(c);
    r.appendChild(txt(text, 'Regular', 16, enabled === false ? OUT : ON)); return r; };
  const buttons = (parent, items) => { const r = al('HORIZONTAL', 'Buttons', { itemSpacing: 8, paddingLeft: 20, paddingRight: 20, paddingTop: 8, primaryAxisAlignItems: 'MAX' }); parent.appendChild(r); fill(r);
    for (const [t, kind] of items) { const b = al('HORIZONTAL', t, { paddingLeft: 20, paddingRight: 20, counterAxisAlignItems: 'CENTER', cornerRadius: 20 }); if (kind === 'filled') b.fills = solid(PRIMARY); else if (kind === 'off') b.fills = solid(ON, 0.12); else if (kind === 'outline') { b.strokes = solid(OUT); b.strokeWeight = 1; } r.appendChild(b); b.counterAxisSizingMode = 'FIXED'; b.resize(b.width, 40); b.appendChild(txt(t, 'Medium', 14, kind === 'filled' ? 'ffffff' : kind === 'off' ? OUT : PRIMARY)); }
    return r; };
  const note = (frame, text) => { const n = al('VERTICAL', 'Design note', { paddingLeft: 12, paddingRight: 12, paddingTop: 8, paddingBottom: 8, cornerRadius: 12 }); n.fills = solid('fff4cc'); absAdd(frame, n, 0, 0); n.resize(frame.width - 32, 40); n.counterAxisSizingMode = 'FIXED'; n.primaryAxisSizingMode = 'AUTO'; const t = txt(text, 'Medium', 12, '5c4400'); n.appendChild(t); t.layoutSizingHorizontal = 'FILL'; t.textAutoResize = 'HEIGHT'; n.x = 16; n.y = 44; n.name = 'Design note (not in the app)'; return n; };
  const badge = (text, bgc, fg) => { const b = al('HORIZONTAL', 'Badge ' + text, { paddingLeft: 5, paddingRight: 5, paddingTop: 1, paddingBottom: 1, cornerRadius: 4, counterAxisAlignItems: 'CENTER' }); b.fills = solid(bgc); b.appendChild(txt(text, 'Bold', 10, fg)); return b; };
  const songTitles = s => s.findAll(n => n.type === 'TEXT' && n.fontSize === 16 && n.absoluteBoundingBox && n.absoluteBoundingBox.y - s.absoluteBoundingBox.y > 300 && n.absoluteBoundingBox.y - s.absoluteBoundingBox.y < 760).sort((a, b) => a.absoluteBoundingBox.y - b.absoluteBoundingBox.y);
  const rel = (s, n) => ({ x: n.absoluteBoundingBox.x - s.absoluteBoundingBox.x, y: n.absoluteBoundingBox.y - s.absoluteBoundingBox.y, w: n.absoluteBoundingBox.width, h: n.absoluteBoundingBox.height });
  // The artwork square stays in the layout (so the name and controls keep their place at the bottom) but is invisible.
  const hideBigArt = s => { let k = 0; for (const n of s.findAll(n => n.name === 'Artwork' && n.width > 250)) { n.opacity = 0; n.name = 'Artwork (hidden in this mode — keeps the space)'; k++; } return k; };
  const pictureBehind = f => {
    const c = h => ({ r: parseInt(h.slice(0, 2), 16) / 255, g: parseInt(h.slice(2, 4), 16) / 255, b: parseInt(h.slice(4, 6), 16) / 255, a: 1 });
    const pic = figma.createRectangle(); pic.name = 'Song background (picture)'; pic.resize(f.width, f.height);
    pic.fills = [{ type: 'GRADIENT_LINEAR', gradientTransform: [[0.6, 0.8, -0.2], [-0.8, 0.6, 0.6]], gradientStops: [{ position: 0, color: c('f59e0b') }, { position: 0.5, color: c('e8590c') }, { position: 1, color: c('7f1d1d') }] }];
    const shade = figma.createRectangle(); shade.name = 'Readability shade'; shade.resize(f.width, f.height);
    shade.fills = [{ type: 'GRADIENT_LINEAR', gradientTransform: [[0, 1, 0], [-1, 0, 1]], gradientStops: [{ position: 0, color: { r: 0, g: 0, b: 0, a: 0.35 } }, { position: 0.5, color: { r: 0, g: 0, b: 0, a: 0.25 } }, { position: 1, color: { r: 0, g: 0, b: 0, a: 0.8 } }] }];
    f.insertChild(0, shade); f.insertChild(0, pic);
    for (const x of [pic, shade]) { if (f.layoutMode && f.layoutMode !== 'NONE') x.layoutPositioning = 'ABSOLUTE'; x.x = 0; x.y = 0; }
  };
  const made = [];
  const finish = async (s) => { made.push(s.name); await makeDark(s); };

  // ---- Home: New badge, multi-select, bulk actions, one delete confirmation ----
  await step('01.15 new badge', async () => {
    const s = await newScreen('01.01 Home / Default', '01.15 Home / New song badge');
    const t = songTitles(s)[0];
    if (t) { const p = rel(s, t); absAdd(s, badge('NEW', PRIMARY, 'ffffff'), p.x + Math.min(p.w, 200) + 8, p.y + 3); }
    const c = findText(s, x => x === 'All songs'); if (c) { const p = rel(s, c); const pl = badge('+1 new', TONAL, ON); absAdd(s, pl, 230, p.y + 8); }
    note(s, 'NEW shows on songs Cantus found since you last looked (first scan marks nothing). It goes when the song is played, marked as seen, or after 7 days. Song rows now have a More (three dots) button for Song options.');
    await finish(s);
  });
  await step('01.16 selection', async () => {
    const s = await newScreen('01.01 Home / Default', '01.16 Home / Selecting songs');
    const ts = songTitles(s).slice(0, 4);
    ts.forEach((t, i) => { const p = rel(s, t); const on = i !== 2; if (on) { const r = figma.createRectangle(); r.name = 'Selected row'; r.resize(s.width, 64); r.fills = solid(TONAL, 0.7); r.opacity = 0.45; absAdd(s, r, 0, p.y - 12); s.insertChild(Math.max(0, s.children.indexOf(r) - 1), r); }
      const c = figma.createEllipse(); c.name = on ? 'Tick on' : 'Tick off'; c.resize(24, 24); c.fills = on ? solid(PRIMARY) : solid('000000', 0.2); c.strokes = solid('ffffff'); c.strokeWeight = 2; absAdd(s, c, 32, p.y - 2); });
    for (const n of s.findAll(n => /^(Mini player|Navigation bar)$/.test(n.name))) n.visible = false; // the selection bar replaces them
    const bar = al('VERTICAL', 'Selection bar', { paddingTop: 6, paddingBottom: 18, itemSpacing: 4 }); bar.fills = solid('ece6f0'); absAdd(s, bar, 0, 0); bar.resize(s.width, 100); bar.counterAxisSizingMode = 'FIXED'; bar.primaryAxisSizingMode = 'AUTO';
    const top = al('HORIZONTAL', 'Count row', { paddingLeft: 16, paddingRight: 16, itemSpacing: 16, counterAxisAlignItems: 'CENTER' }); bar.appendChild(top); fill(top);
    top.appendChild(txt('Cancel', 'Medium', 14, PRIMARY)); const cnt = txt('3 selected', 'SemiBold', 18, ON); top.appendChild(cnt); cnt.layoutGrow = 1; top.appendChild(txt('Select all', 'Medium', 13, PRIMARY)); top.appendChild(txt('More', 'Medium', 13, PRIMARY));
    const acts = al('HORIZONTAL', 'Actions', { paddingLeft: 12, paddingRight: 12, primaryAxisAlignItems: 'SPACE_BETWEEN' }); bar.appendChild(acts); fill(acts); acts.primaryAxisSizingMode = 'FIXED';
    for (const a of ['Play', 'Shuffle', 'Add to playlist', 'Delete', 'More']) acts.appendChild(txt(a, 'Medium', 12, VAR));
    bar.y = s.height - bar.height;
    note(s, 'Long-press a song to start selecting; tap to add or remove; Back or Cancel clears. The bar replaces the mini player and tabs. ⋮ in the bar: Select all, Deselect all, Invert selection.');
    await finish(s);
  });
  await step('01.17 bulk', async () => {
    const s = await newScreen('01.01 Home / Default', '01.17 Home / Selected songs actions');
    sheet(s, '3 songs selected', sh => {
      for (const a of ['Play selected', 'Shuffle selected', 'Play next', 'Add to queue', 'Add to playlist…', 'New playlist from selection', 'Add to favourites', 'Remove from this playlist', 'Mark as seen (not new)', 'Share audio files', 'Refresh song info']) row(sh, a);
      row(sh, 'Delete from device…', null, 'b3261e');
    });
    await finish(s);
  });
  await step('01.18 delete', async () => {
    const s = await newScreen('01.14 Home / Delete song', '01.18 Home / Delete (Android asks once)');
    for (const n of s.findAll(n => n.name === 'Dialog' || /^Delete /.test(n.name))) { if (n.type !== 'TEXT' && n.parent === s) n.visible = false; }
    dialog(s, 'Allow Cantus to delete these 3 audio files?', d => { para(d, 'Android\'s own question (Android 11 and newer). Cantus no longer asks first. Deny = nothing changes.', 13, VAR); buttons(d, [['Deny', 'text'], ['Allow', 'text']]); });
    note(s, 'After Allow, Cantus checks the files are really gone, then removes them from playlists, Favourites, gems, the queue and counts. "Deleted 2 of 3" if Android kept one. Android 8–10: Cantus asks instead (Android has no box there).');
    await finish(s);
  });

  // ---- Full player: one picture at a time ----
  await step('06.19 look sheet', async () => {
    const s = await newScreen('06.01 Playback / Full Player (Classic)', '06.19 Playback / Player look for this song');
    sheet(s, 'Player look for this song', sh => {
      para(sh, 'Only one picture shows at a time. Your artwork and background stay saved either way.', 13, VAR);
      radio(sh, 'Follow More → Appearance (Artwork only)', true); radio(sh, 'Artwork only', false); radio(sh, 'Background only', false); radio(sh, 'Minimal', false);
      row(sh, 'Add a background image');
    });
    await finish(s);
  });
  await step('06.20 background only', async () => {
    const s = await newScreen('06.02 Playback / Full Player (Immersive)', '06.20 Playback / Background only');
    hideBigArt(s); pictureBehind(s);
    note(s, 'Background only: the song\'s own background fills the screen; no artwork square. Dim and blur from Appearance → Full player. Songs without a background show their artwork.');
    await finish(s);
  });
  await step('06.21 minimal', async () => {
    const s = await newScreen('06.01 Playback / Full Player (Classic)', '06.21 Playback / Minimal');
    const k = hideBigArt(s); out.push('minimal: hid ' + k + ' picture layer(s)');
    note(s, 'Minimal: no artwork and no background; theme colours with a soft gradient. The space goes to the lyrics when they are open.');
    await finish(s);
  });
  await step('06.22 menu', async () => {
    const s = await newScreen('06.01 Playback / Full Player (Classic)', '06.22 Playback / Player menu (Dec 21)');
    sheet(s, null, sh => { for (const a of ['Song info', 'Add to playlist…', 'Go to album', 'Go to artist', 'Player look: Artwork only (default)', 'Change artwork', 'Change background image', 'Adjust image position', 'Restore default appearance', 'Find the right song info', 'Equalizer']) row(sh, a); row(sh, 'Delete from device', null, 'b3261e'); });
    await finish(s);
  });
  await step('06.23 song info', async () => {
    const s = await newScreen('06.13 Playback / Song information', '06.23 Playback / Song info (title long-press)');
    const w = al('VERTICAL', 'Song info actions', { paddingTop: 8, paddingBottom: 8 }); w.fills = solid('fef7ff'); absAdd(s, w, 0, 330); w.resize(s.width, 40); w.counterAxisSizingMode = 'FIXED'; w.primaryAxisSizingMode = 'AUTO';
    chips(w, ['Edit info', 'Find the right match', 'Refresh info', 'Change artwork', 'Change background', 'View lyrics', 'Share', 'Open folder'], []);
    note(s, 'Opens from: press and hold the song title in the full player (music keeps playing; Back returns to the player), or ⋮ → Song info on any song. Also shows File, Online info (source, match, ids, attribution) and Your listening. Edits are kept in Cantus; files are never changed.');
    await finish(s);
  });

  // ---- Gems ----
  const gemSheet = (s, start, len, end, problem) => sheet(s, 'Save a gem', sh => {
    para(sh, 'Aeroplane • Paal Dabba • 2:48', 13, VAR);
    const r = al('HORIZONTAL', 'Times', { paddingLeft: 20, paddingRight: 20, primaryAxisAlignItems: 'SPACE_BETWEEN' }); sh.appendChild(r); fill(r); r.primaryAxisSizingMode = 'FIXED';
    for (const [k, v, c] of [['START', start, ON], ['LENGTH', len, PRIMARY], ['END', end, ON]]) { const col = al('VERTICAL', k, { itemSpacing: 2, counterAxisAlignItems: 'CENTER' }); r.appendChild(col); col.appendChild(txt(k, 'Medium', 11, VAR)); col.appendChild(txt(v, 'SemiBold', 22, c)); }
    const track = figma.createRectangle(); track.name = 'Range slider'; track.resize(372, 8); track.cornerRadius = 4; track.fills = solid(TONAL); const tw = al('HORIZONTAL', 'Slider', { paddingLeft: 20, paddingRight: 20, paddingTop: 10, paddingBottom: 10 }); tw.appendChild(track); sh.appendChild(tw);
    const b = al('HORIZONTAL', 'Now buttons', { paddingLeft: 20, paddingRight: 20, itemSpacing: 8 }); sh.appendChild(b); fill(b);
    for (const t of ['Start now', 'End now']) { const x = al('HORIZONTAL', t, { primaryAxisAlignItems: 'CENTER', counterAxisAlignItems: 'CENTER', cornerRadius: 20 }); x.fills = solid(TONAL); b.appendChild(x); x.layoutGrow = 1; x.counterAxisSizingMode = 'FIXED'; x.resize(100, 40); x.appendChild(txt(t, 'Medium', 14, ON)); }
    if (problem) para(sh, problem, 13, 'b3261e');
    chips(sh, ['Hook', 'Chorus', 'Verse', 'Intro', 'Drop', 'Custom…'], 'Chorus');
    row(sh, 'Preview this part', 'Plays only ' + len + ', then stops');
    buttons(sh, [['Cancel', 'outline'], ['Save gem', problem ? 'off' : 'filled']]);
  });
  await step('06.24 gem', async () => { const s = await newScreen('06.01 Playback / Full Player (Classic)', '06.24 Playback / Save a gem (start and end)'); gemSheet(s, '0:45', '0:35', '1:20', null);
    note(s, 'Start now sets only the start, End now only the end, each from the exact position when pressed. Preview stops at the end and puts the song back where it was. Saved gems: Playlists → Gems → Edit.'); await finish(s); });
  await step('06.25 gem invalid', async () => { const s = await newScreen('06.01 Playback / Full Player (Classic)', '06.25 Playback / Save a gem (end before start)'); gemSheet(s, '1:20', '–', '0:50', 'The end must be after the start'); await finish(s); });

  // ---- Up next: shuffle and Recently Added → All songs ----
  await step('06.26 up next', async () => {
    const s = await newScreen('06.06 Playback / Up next', '06.26 Playback / Up next (Recently added → All songs)');
    note(s, 'Every Shuffle makes a fresh order (never the last one) and starts with the playing song, so none is skipped; Play next really plays next while shuffled. Recently added carries on with the rest of All songs when it ends (repeat off): "Playing from" then says All songs.');
    await finish(s);
  });

  // ---- More: Appearance → Full player, updates ----
  await step('05.15 appearance', async () => {
    const s = await newScreen('05.03 More / Appearance', '05.15 More / Appearance — Full player');
    sheet(s, 'Full player', sh => {
      chips(sh, ['Artwork', 'Background', 'Minimal'], 'Artwork');
      row(sh, 'Show song artwork', 'The song\'s picture, large • ON'); row(sh, 'Show custom background image', 'Turning one on turns the other off; both off = Minimal • OFF');
      row(sh, 'Background dim 45% • Background blur None', 'Shown for Background');
      para(sh, 'Artwork style', 13, PRIMARY, 'SemiBold'); chips(sh, ['Classic', 'Immersive', 'Blurred', 'Gradient'], 'Classic');
      row(sh, 'Restore default appearance', null, PRIMARY);
    });
    await finish(s);
  });
  await step('05.16 update', async () => {
    const s = await newScreen('05.12 More / About', '05.16 More / Update available');
    dialog(s, 'Update available', d => { for (const [k, v] of [['Installed', '1.0.0'], ['Available', '1.1.0'], ['Released', '22 Dec 2026'], ['Download', '7 MB']]) row(d, k + '   ' + v); para(d, 'What\'s new: one picture at a time in the player, select many songs, Song info, …', 13, VAR); buttons(d, [['Skip this version', 'text'], ['Later', 'text'], ['Update now', 'filled']]); });
    await finish(s);
  });
  await step('05.17 downloading', async () => {
    const s = await newScreen('05.12 More / About', '05.17 More / Update downloading');
    dialog(s, 'Update available', d => { const bar = figma.createRectangle(); bar.name = 'Progress 61%'; bar.resize(200, 4); bar.fills = solid(PRIMARY); const w = al('HORIZONTAL', 'Progress', { paddingLeft: 20 }); w.appendChild(bar); d.appendChild(w); para(d, 'Downloading… 61%', 13, VAR); para(d, 'Failure states: "Download failed — Try again"; "The download is damaged (checksum)"; "Signed with a different key"; "Allow installing" opens Android\'s Install unknown apps setting.', 12, 'b3261e'); buttons(d, [['Cancel', 'text']]); });
    await finish(s);
  });
  await step('05.18 about updates', async () => {
    const s = await newScreen('05.12 More / About', '05.18 More / About — Updates');
    sheet(s, 'Updates', sh => { row(sh, 'Check for updates', 'Cantus is up to date • checked 21 Dec, 23:00'); row(sh, 'Check automatically', 'When Cantus opens, at most twice a day • ON'); row(sh, 'Include preview versions', 'Test versions that may not be finished • OFF'); row(sh, 'Cantus on GitHub', 'github.com/Nash1969/Cantus'); });
    await finish(s);
  });

  report('Done.\nNew: ' + made.join(', ') + '\n' + out.join('\n') + '\nErrors: ' + errors.join('; '));
