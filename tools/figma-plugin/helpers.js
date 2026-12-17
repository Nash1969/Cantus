// Cantus Figma helpers (kept in the repo: the scratch folder gets cleaned). Pasted in front of each one-off script.
  const errors = [];
  const out = [];
  const report = (msg) => {
    figma.showUI("<textarea id=t style=\"width:100%;height:96vh;font:11px monospace\"></textarea><script>onmessage=e=>{const t=document.getElementById(\"t\");t.value=e.data.pluginMessage;t.focus();t.select();}</script>", { width: 600, height: 300, title: 'Cantus result' });
    figma.ui.postMessage(msg);
  };
  const step = async (name, fn) => { try { await fn(); } catch (e) { errors.push(name + ': ' + (e && e.message ? e.message : String(e))); } };
  const page = figma.currentPage;
  for (const style of ['Regular', 'Medium', 'SemiBold', 'Bold']) await figma.loadFontAsync({ family: 'Roboto', style });
  const hex = h => ({ r: parseInt(h.slice(0, 2), 16) / 255, g: parseInt(h.slice(2, 4), 16) / 255, b: parseInt(h.slice(4, 6), 16) / 255 });
  const toHex = c => [c.r, c.g, c.b].map(v => Math.round(v * 255).toString(16).padStart(2, '0')).join('');
  const solid = (h, o) => o == null ? [{ type: 'SOLID', color: hex(h) }] : [{ type: 'SOLID', color: hex(h), opacity: o }];
  const PRIMARY = '5b48b5', ON = '1d1b20', VAR = '49454f', OUT = '79747e', TONAL = 'e8def8', CARD = 'f3edf7', SHEET = 'f7f2fa';
  const txt = (s, style, size, color) => { const t = figma.createText(); t.fontName = { family: 'Roboto', style }; t.characters = s; t.fontSize = size; t.fills = solid(color || ON); return t; };
  const al = (dir, name, props) => { const f = figma.createFrame(); f.name = name; f.layoutMode = dir; f.primaryAxisSizingMode = 'AUTO'; f.counterAxisSizingMode = 'AUTO'; f.fills = []; if (props) Object.assign(f, props); return f; };
  const fill = n => { n.layoutSizingHorizontal = 'FILL'; return n; };
  const setVec = (n, h) => { for (const v of n.findAll(k => k.type === 'VECTOR' || k.type === 'BOOLEAN_OPERATION')) v.fills = solid(h); };
  const comp = name => page.findOne(c => c.type === 'COMPONENT' && c.name === name);
  const screen = n => page.findOne(c => c.type === 'FRAME' && c.name === n);
  const label = n => page.findOne(c => c.type === 'TEXT' && c.name === 'Label / ' + n);
  const loadAll = async (root) => { const list = root.type === 'TEXT' ? [root] : root.findAll(n => n.type === 'TEXT'); for (const t of list) { if (!t.characters.length) continue; for (const f of t.getRangeAllFontNames(0, t.characters.length)) await figma.loadFontAsync(f); } };
  const go = id => ({ trigger: { type: 'ON_CLICK' }, actions: [{ type: 'NODE', destinationId: id, navigation: 'NAVIGATE', transition: { type: 'DISSOLVE', easing: { type: 'EASE_OUT' }, duration: 0.2 }, preserveScrollPosition: false }] });
  const back = () => ({ trigger: { type: 'ON_CLICK' }, actions: [{ type: 'BACK' }] });
  const MAP = {
    fef7ff: '141218', fffbfe: '1d1b20', f7f2fa: '1d1b20', f3edf7: '211f26', ece6f0: '2b2930', e6e0e9: '36343b',
    e7e0ec: '49454f', e8def8: '4a4458', '1d1b20': 'e6e0e9', '49454f': 'cac4d0', '79747e': '938f99', cac4d0: '49454f',
    '5b48b5': 'd0bcff', b3261e: 'f2b8b5', '322f35': 'e6e0e9', f5eff7: '322f35', d0bcff: '5b48b5', '21005d': 'eaddff',
    '1d192b': 'e8def8', ffffff: '2b2930', fdf7ff: '141218',
  };
  const near = (h) => { if (MAP[h]) return h; const c = hex(h); for (const k of Object.keys(MAP)) { const d = hex(k); if (Math.abs(c.r - d.r) + Math.abs(c.g - d.g) + Math.abs(c.b - d.b) < 0.025) return k; } return null; };
  const solidOf = n => (n && 'fills' in n && Array.isArray(n.fills)) ? n.fills.find(f => f.type === 'SOLID' && f.visible !== false) : null;
  const behind = (n, s) => { for (let p = n.parent; p && p !== s.parent; p = p.parent) { const f = solidOf(p); if (f && (f.opacity ?? 1) > 0.5) return toHex(f.color); } return 'fef7ff'; };
  const isLeaf = n => n.type === 'TEXT' || n.type === 'VECTOR' || n.type === 'BOOLEAN_OPERATION';
  const mapPaint = (p, node, s) => {
    if (p.type === 'SOLID') {
      const h = toHex(p.color);
      if (near(h) === 'ffffff') {
        if (isLeaf(node)) { const b = near(behind(node, s)); if (b === '5b48b5') return Object.assign({}, p, { color: hex('381e72') }); if (b === 'b3261e') return Object.assign({}, p, { color: hex('601410') }); return p; }
        return Object.assign({}, p, { color: hex(MAP.ffffff) });
      }
      if (node.type === 'TEXT' && p.color.r < 0.08 && p.color.g < 0.08 && p.color.b < 0.08) return Object.assign({}, p, { color: hex('e6e0e9') });
      const k = near(h); return k ? Object.assign({}, p, { color: hex(MAP[k]) }) : p;
    }
    return p;
  };
  const darken = async (s) => {
    await loadAll(s);
    const changes = [];
    for (const n of [s, ...s.findAll(() => true)]) {
      if (n.type === 'TEXT' && n.fills === figma.mixed) { for (const seg of n.getStyledTextSegments(['fills'])) changes.push(() => n.setRangeFills(seg.start, seg.end, seg.fills.map(p => mapPaint(p, n, s)))); continue; }
      if ('fills' in n && Array.isArray(n.fills) && n.fills.length) { const f = n.fills.map(p => mapPaint(p, n, s)); changes.push(() => { n.fills = f; }); }
      if ('strokes' in n && Array.isArray(n.strokes) && n.strokes.length) { const k = n.strokes.map(p => mapPaint(p, n, s)); changes.push(() => { n.strokes = k; }); }
    }
    for (const c of changes) { try { c(); } catch (e) { if (errors.length < 10) errors.push(s.name + ': ' + e.message); } }
  };
  const chips = (parent, items, selected) => {
    const r = al('HORIZONTAL', 'Chips', { itemSpacing: 8, paddingLeft: 16, paddingRight: 16, paddingBottom: 8 }); parent.appendChild(r); fill(r); r.layoutWrap = 'WRAP'; r.counterAxisSpacing = 8;
    for (const c of items) { const on = c === selected || (Array.isArray(selected) && selected.includes(c)); const ch = al('HORIZONTAL', c, { paddingLeft: 12, paddingRight: 12, itemSpacing: 6, counterAxisAlignItems: 'CENTER', cornerRadius: 8 }); if (on) ch.fills = solid(TONAL); else { ch.strokes = solid(OUT); ch.strokeWeight = 1; } r.appendChild(ch); ch.counterAxisSizingMode = 'FIXED'; ch.resize(ch.width, 32); ch.appendChild(txt(c, 'Medium', 13, on ? ON : VAR)); }
    return r;
  };
  const para = (parent, text, size, color, style) => { const w = al('HORIZONTAL', 'Text', { paddingLeft: 20, paddingRight: 20, paddingTop: 4, paddingBottom: 4 }); parent.appendChild(w); fill(w); const t = txt(text, style || 'Regular', size, color); w.appendChild(t); t.layoutSizingHorizontal = 'FILL'; t.textAutoResize = 'HEIGHT'; return w; };
  const setText = async (t, s) => { await loadAll(t); t.characters = s; };
  /** Clone a frame as a new screen at the end of its section row, with a label above it. */
  const newScreen = async (fromName, newName) => {
    const src = screen(fromName); if (!src) throw new Error('No frame ' + fromName);
    for (const x of [screen(newName), screen(newName + ' (dark)'), label(newName), label(newName + ' (dark)')]) if (x) x.remove();
    const sec = src.parent; const s = src.clone(); s.name = newName; sec.appendChild(s);
    const frames = sec.children.filter(c => c.type === 'FRAME' && c !== s);
    s.x = Math.max(...frames.map(c => c.x + c.width)) + 480; s.y = src.y;
    const lsrc = label(fromName); if (lsrc) { const l = lsrc.clone(); sec.appendChild(l); await loadAll(l); l.characters = newName; l.name = 'Label / ' + newName; l.x = s.x; l.y = lsrc.y; }
    if (sec.type === 'SECTION') sec.resizeWithoutConstraints(Math.max(sec.width, s.x + s.width + 560), sec.height);
    await loadAll(s);
    return s;
  };
  const makeDark = async (s) => {
    const d = s.clone(); d.name = s.name + ' (dark)'; s.parent.appendChild(d); d.x = s.x + 440; d.y = s.y;
    await darken(d);
    const ls = label(s.name); if (ls) { const l = ls.clone(); s.parent.appendChild(l); await loadAll(l); l.characters = d.name; l.name = 'Label / ' + d.name; l.x = d.x; l.y = ls.y; }
    return d;
  };
