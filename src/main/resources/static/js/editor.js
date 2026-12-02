(() => {
  'use strict';
  const CFG = window.WF_CONFIG;
  const $ = (s, el = document) => el.querySelector(s);
  const wrap = $('#canvas-wrap'), canvas = $('#canvas'), nodeLayer = $('#nodes');
  const edgeLayer = $('#edge-layer'), tmpLine = $('#tmp-line'), logBox = $('#log-body');
  const SVGNS = 'http://www.w3.org/2000/svg';
  const START_TYPE = 'input';            // 开始节点类型：有且只有一个，唯一的运行入口

  const nodes = new Map();   // id -> {id,type,name,config,position}
  const els = new Map();     // id -> DOM
  const outPre = new Map();  // 运行输出区：nodeId -> <pre>
  let edges = [];            // [{from,to}]
  let selected = { kind: null, id: null };
  let running = false;

  /* ---------- 工具 ---------- */
  function h(tag, attrs = {}, ...kids) {
    const el = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs)) {
      if (k === 'class') el.className = v;
      else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
      else el.setAttribute(k, v);
    }
    kids.flat().forEach(c => el.append(c));
    return el;
  }
  const truncate = (s, n) => s.length > n ? s.slice(0, n) + '…' : s;
  function unique(base, used) {
    if (!used.has(base)) return base;
    let i = 2; while (used.has(`${base}_${i}`)) i++;
    return `${base}_${i}`;
  }
  function setStatus(msg, isErr = false) {
    const s = $('#status'); s.textContent = msg; s.className = isErr ? 'err' : '';
  }
  async function api(url, options) {
    const res = await fetch(url, options);
    let body = null;
    try { body = await res.json(); } catch (_) { /* 无 body */ }
    if (!res.ok) throw new Error((body && body.message) || `请求失败(${res.status})`);
    return body;
  }
  const startNode = () => [...nodes.values()].find(n => n.type === START_TYPE);
  const DB_DEFAULT_URL = {
      mysql: 'jdbc:mysql://localhost:3306/test',
      postgresql: 'jdbc:postgresql://localhost:5432/test',
    };
  /* ---------- 节点类型定义（新增节点类型时在此扩展） ---------- */
  const SCHEMAS = {
    input: {
      label: '开始',
      defaults: () => ({ mappings: [{
        inputKey: unique('question', allInputKeys()),
        variable: unique('user_question', allVars()) }] }),
      summary: c => (c.mappings || []).map(m => `${m.inputKey} → ${m.variable}`).join('\n') || '（无输入参数）',
      outputVars: c => (c.mappings || []).map(m => m.variable).filter(Boolean),
    },
    llm: {
      label: '大模型',
      defaults: () => ({ model: 'qwen-plus', systemPrompt: '', userPrompt: '',
                         temperature: 0.7, outputVariable: unique('result', allVars()) }),
      summary: c => `${c.model || '(默认模型)'}\n${truncate(c.userPrompt || '', 40)}`,
      outputVars: c => c.outputVariable ? [c.outputVariable] : [],
    },
    alert: {
     label: '弹窗提示',
     // terminal: true,
      defaults: () => ({ variable: '', message: '' }),
      summary: c => c.variable ? `弹出变量: ${c.variable}`
                  : c.message ? truncate(c.message, 40) : '（显示所有上游变量）',
      outputVars: () => [],
    },
    db: {
      label: '数据库查询',
      defaults: () => ({
        dbType: 'mysql', url: DB_DEFAULT_URL.mysql, username: '', password: '',
        inputVariable: '', outputVariable: unique('db_result', allVars()),
      }),
      summary: c => `${c.dbType} · ${truncate(c.url || '', 26)}\n输出: ${c.outputVariable || ''}`,
      outputVars: c => c.outputVariable ? [c.outputVariable] : [],
    },
  };
  function allVars() {
    const s = new Set();
    nodes.forEach(n => SCHEMAS[n.type] && SCHEMAS[n.type].outputVars(n.config).forEach(v => s.add(v)));
    return s;
  }
  function allInputKeys() {
    const s = new Set();
    nodes.forEach(n => n.type === START_TYPE && (n.config.mappings || []).forEach(m => s.add(m.inputKey)));
    return s;
  }

  /* ---------- 节点 ---------- */
  function nextId(type) { let i = 1; while (nodes.has(`${type}_${i}`)) i++; return `${type}_${i}`; }

  function addNode(type, pos, data) {
    const schema = SCHEMAS[type];
    if (!schema) { setStatus(`前端暂不支持节点类型: ${type}`, true); return null; }
    if (type === START_TYPE && startNode()) { setStatus('开始节点已存在，一个工作流只能有一个', true); return null; }
    const id = (data && data.id) || nextId(type);
    const n = {
      id, type,
      name: (data && data.name) || `${schema.label} ${id.split('_').pop()}`,
      config: (data && data.config) || schema.defaults(),
      position: pos,
    };
    nodes.set(id, n);
    mountNode(n);
    return n;
  }

  function mountNode(n) {
    const isStart = n.type === START_TYPE;
    const head = h('div', { class: 'node-head' }, h('span', { class: 'ttl' }));
    if (isStart) {   // 只有开始节点有运行按钮
      head.append(h('button', { class: 'run', title: '运行工作流',
        onclick: e => { e.stopPropagation(); runWorkflow(); },
        onmousedown: e => e.stopPropagation() }, '▶'));
    }
    const el = h('div', { class: `node ${n.type}`, 'data-id': n.id },
      isStart ? '' : h('div', { class: 'port in', title: '输入' }),   // 开始节点不能被连入
      head,
      h('pre', { class: 'node-body' }),
      //h('div', { class: 'port out', title: '拖动到另一节点左侧圆点以连线' })),
      SCHEMAS[n.type].terminal ? '' : h('div', { class: 'port out', title: '拖动到另一节点左侧圆点以连线' }));

    el.addEventListener('mousedown', e => {
      if (e.target.closest('.port.out')) return startConnect(n, e);
      if (e.target.closest('.port.in')) return;
      select('node', n.id);
      startDrag(n, e);
    });
    nodeLayer.append(el);
    els.set(n.id, el);
    refreshNode(n);
    placeNode(n);
  }

  function placeNode(n) {
    const el = els.get(n.id);
    el.style.left = n.position.x + 'px';
    el.style.top = n.position.y + 'px';
  }
  function refreshNode(n) {
    const el = els.get(n.id);
    $('.ttl', el).textContent = n.name || n.id;
    $('.node-body', el).textContent = SCHEMAS[n.type].summary(n.config);
    renderEdges();
  }
  function setNodeStatus(id, cls) {
    const el = els.get(id); if (!el) return;
    el.classList.remove('running', 'done', 'error');
    if (cls) el.classList.add(cls);
  }
  function removeNode(id) {
    els.get(id)?.remove(); els.delete(id); nodes.delete(id);
    edges = edges.filter(e => e.from !== id && e.to !== id);
    select(null, null);
  }

  function startDrag(n, e) {
    const sx = e.clientX, sy = e.clientY, ox = n.position.x, oy = n.position.y;
    const move = ev => {
      n.position.x = Math.max(0, ox + ev.clientX - sx);
      n.position.y = Math.max(0, oy + ev.clientY - sy);
      placeNode(n); renderEdges();
    };
    const up = () => { document.removeEventListener('mousemove', move); document.removeEventListener('mouseup', up); };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', up);
  }

  /* ---------- 连线 ---------- */
  const edgeKey = e => `${e.from}->${e.to}`;
  function portPos(id, side) {
    const n = nodes.get(id), el = els.get(id); if (!n || !el) return null;
    return { x: n.position.x + (side === 'out' ? el.offsetWidth : 0), y: n.position.y + el.offsetHeight / 2 };
  }
  function bezier(a, b) {
    const dx = Math.max(40, Math.abs(b.x - a.x) / 2);
    return `M ${a.x} ${a.y} C ${a.x + dx} ${a.y}, ${b.x - dx} ${b.y}, ${b.x} ${b.y}`;
  }
  function svgEl(tag, attrs) {
    const el = document.createElementNS(SVGNS, tag);
    for (const [k, v] of Object.entries(attrs)) el.setAttribute(k, v);
    return el;
  }
  function renderEdges() {
    edgeLayer.replaceChildren();
    edges.forEach(e => {
      const a = portPos(e.from, 'out'), b = portPos(e.to, 'in'); if (!a || !b) return;
      const d = bezier(a, b);
      const sel = selected.kind === 'edge' && selected.id === edgeKey(e);
      const hit = svgEl('path', { d, class: 'edge-hit' });
      hit.addEventListener('click', ev => { ev.stopPropagation(); select('edge', edgeKey(e)); });
      edgeLayer.append(svgEl('path', { d, class: 'edge' + (sel ? ' sel' : '') }), hit);
    });
  }
  function canvasPoint(ev) {
    const r = canvas.getBoundingClientRect();
    return { x: ev.clientX - r.left, y: ev.clientY - r.top };
  }
  function hasPath(a, b, seen = new Set()) {
    if (a === b) return true;
    if (seen.has(a)) return false;
    seen.add(a);
    return edges.some(e => e.from === a && hasPath(e.to, b, seen));
  }
  function tryConnect(from, to) {
    if (from === to) return setStatus('不能连接到自身', true);
    if (nodes.get(to).type === START_TYPE) return setStatus('开始节点不能有上游连线', true);
    if (edges.some(e => e.from === from && e.to === to)) return setStatus('连线已存在', true);
    if (hasPath(to, from)) return setStatus('不能形成环（当前版本不支持循环）', true);
    edges.push({ from, to });
    setStatus('');
    renderEdges();
  }
  function startConnect(n, e) {
    e.preventDefault(); e.stopPropagation();
    const from = portPos(n.id, 'out');
    const move = ev => tmpLine.setAttribute('d', bezier(from, canvasPoint(ev)));
    const up = ev => {
      document.removeEventListener('mousemove', move);
      document.removeEventListener('mouseup', up);
      tmpLine.setAttribute('d', '');
      const port = ev.target.closest && ev.target.closest('.port.in');
      if (port) tryConnect(n.id, port.closest('.node').dataset.id);
    };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', up);
  }

  /* ---------- 选择与属性面板 ---------- */
  function select(kind, id) {
    selected = { kind, id };
    els.forEach((el, nid) => el.classList.toggle('selected', kind === 'node' && nid === id));
    renderEdges();
    renderProps();
  }
  canvas.addEventListener('mousedown', e => {
    if (e.target === canvas || e.target === nodeLayer) select(null, null);
  });
  document.addEventListener('keydown', e => {
    if (e.key !== 'Delete' && e.key !== 'Backspace') return;
    if (/^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)) return;
    if (selected.kind === 'node') removeNode(selected.id);
    else if (selected.kind === 'edge') { edges = edges.filter(x => edgeKey(x) !== selected.id); select(null, null); }
  });

  function field(label, control, hint) {
    return h('label', { class: 'fld' }, h('span', {}, label), control, hint ? h('small', {}, hint) : '');
  }
  function textInput(value, onInput, ph = '', type = 'text') {
    const el = h('input', { type, placeholder: ph });
    el.value = value ?? '';
    el.addEventListener('input', () => onInput(el.value));
    return el;
  }
  function textArea(value, onInput, rows = 4) {
    const el = h('textarea', { rows: String(rows) });
    el.value = value ?? '';
    el.addEventListener('input', () => onInput(el.value));
    return el;
  }

  function renderProps() {
    const box = $('#props'); box.replaceChildren();
    if (selected.kind !== 'node') {
      box.append(h('p', { class: 'hint' },
        '选中节点后在此编辑属性。拖动节点右侧圆点到另一节点左侧圆点即可连线；选中节点或连线后按 Delete 删除。工作流只能通过「开始」节点上的 ▶ 运行。'));
      return;
    }
    const n = nodes.get(selected.id), c = n.config;
    box.append(h('h4', {}, `${SCHEMAS[n.type].label}节点`), h('div', { class: 'nid' }, `ID: ${n.id}`),
      field('节点名称', textInput(n.name, v => { n.name = v; refreshNode(n); })));

    if (n.type === START_TYPE) {
      const list = h('div');
      const draw = () => {
        list.replaceChildren();
        c.mappings.forEach((m, i) => list.append(h('div', { class: 'maprow' },
          textInput(m.inputKey, v => { m.inputKey = v; refreshNode(n); }, '入参字段'), '→',
          textInput(m.variable, v => { m.variable = v; refreshNode(n); }, '变量名'),
          h('button', { onclick: () => { c.mappings.splice(i, 1); draw(); refreshNode(n); } }, '×'))));
      };
      draw();
      box.append(h('span', { class: 'fld' }, h('span', {}, '变量名映射'), list,
        h('button', { onclick: () => { c.mappings.push({ inputKey: '', variable: '' }); draw(); } }, '＋ 添加映射'),
        h('small', {}, '入参字段：运行时需要填写的参数名；变量名：工作流内部使用的名称。不配置映射则运行时无需输入。')));
    }
    if (n.type === 'alert') {
          const up = upstreamVars(n.id);
          c.variable = c.variable || '';

          const sel = h('select');
          sel.append(h('option', { value: '' }, '— 不指定，使用自定义内容 —'));
          const opts = (!c.variable || up.includes(c.variable)) ? up : [...up, c.variable];
          opts.forEach(v => sel.append(h('option', { value: v },
            up.includes(v) ? v : `${v}（上游不存在）`)));
          sel.value = c.variable;
          sel.addEventListener('change', () => { c.variable = sel.value; refreshNode(n); renderProps(); });

          box.append(field('弹出的变量', sel,
            up.length ? '选择要弹窗显示的上游变量的值' : '请先把上游节点连到本节点，再选择变量'));

          if (!c.variable) {
            box.append(field('自定义内容', textArea(c.message, v => { c.message = v; refreshNode(n); }, 4),
              (up.length ? '可引用：' + up.map(v => `{{${v}}}`).join('  ') + '。' : '') + '留空则显示所有上游变量。'));
          }
      }
    if (n.type === 'llm') {
      box.append(
        field('模型', textInput(c.model, v => { c.model = v; refreshNode(n); }, '如 qwen-plus')),
        field('System Prompt', textArea(c.systemPrompt, v => { c.systemPrompt = v; }, 4)),
        field('User Prompt', textArea(c.userPrompt, v => { c.userPrompt = v; refreshNode(n); }, 4),
              '用 {{变量名}} 引用上游变量'),
        field('温度', textInput(c.temperature, v => {
          const x = parseFloat(v); if (Number.isNaN(x)) delete c.temperature; else c.temperature = x;
        }, '0 ~ 2', 'number')),
        field('输出变量名', textInput(c.outputVariable, v => { c.outputVariable = v; refreshNode(n); }, 'result')));
    }
    if (n.type === 'db') {
      const pw = textInput(c.password, v => { c.password = v; }, '数据库密码', 'password');
      pw.setAttribute('autocomplete', 'new-password');       // 避免浏览器自动填充登录密码

      const typeSel = h('select');
      [['mysql', 'MySQL'], ['postgresql', 'PostgreSQL']].forEach(([v, t]) =>
        typeSel.append(h('option', { value: v }, t)));
      typeSel.value = c.dbType;
      typeSel.addEventListener('change', () => {
        const old = c.dbType;
        c.dbType = typeSel.value;
        // 地址还是旧类型的默认值（或为空）时，自动换成新类型的默认地址
        if (!c.url || c.url === DB_DEFAULT_URL[old]) c.url = DB_DEFAULT_URL[c.dbType];
        refreshNode(n); renderProps();
      });

      box.append(
        field('数据库类型', typeSel),
        field('数据库地址', textInput(c.url, v => { c.url = v; refreshNode(n); }, DB_DEFAULT_URL[c.dbType])),
        field('用户名', textInput(c.username, v => { c.username = v; })),
        field('密码', pw),
        field('查询入参（上游变量）',
              upstreamSelect(n.id, c.inputVariable, '— 所有上游变量 —', v => { c.inputVariable = v; }),
              '选择作为查询条件的上游变量；不指定则传入全部上游变量'),
        field('输出变量名', textInput(c.outputVariable, v => { c.outputVariable = v; refreshNode(n); }, 'db_result'),
              '查询结果（JSON 文本）存入此变量，下游用 {{变量名}} 引用'));
    }
    const actions = h('div', { class: 'actions' });
    if (n.type === START_TYPE) actions.append(h('button', { class: 'primary', onclick: runWorkflow }, '▶ 运行工作流'));
    actions.append(h('button', { class: 'danger', onclick: () => removeNode(n.id) }, '删除节点'));
    box.append(actions);
  }
  function upstreamSelect(nodeId, current, emptyLabel, onChange) {
    const up = upstreamVars(nodeId);
    const sel = h('select');
    sel.append(h('option', { value: '' }, emptyLabel));
    const opts = (!current || up.includes(current)) ? up : [...up, current];
    opts.forEach(v => sel.append(h('option', { value: v }, up.includes(v) ? v : `${v}（上游不存在）`)));
    sel.value = current || '';
    sel.addEventListener('change', () => onChange(sel.value));
    return sel;
  }

function upstreamVars(id) {
  const seen = new Set(), stack = [id], vars = [];
  while (stack.length) {
    const cur = stack.pop();
    edges.forEach(e => { if (e.to === cur && !seen.has(e.from)) { seen.add(e.from); stack.push(e.from); } });
  }
  seen.forEach(nid => {
    const n = nodes.get(nid);
    vars.push(...SCHEMAS[n.type].outputVars(n.config));
  });
  return [...new Set(vars)];
}
  /* ---------- 序列化与本地校验 ---------- */
  function toJson() {
    return {
      id: $('#wf-id').value.trim(),
      name: $('#wf-name').value.trim(),
      nodes: [...nodes.values()].map(n => {
        const config = JSON.parse(JSON.stringify(n.config));
        if (n.type === 'llm' && !String(config.model || '').trim()) delete config.model;
        return { id: n.id, type: n.type, name: n.name, config,
                 position: { x: Math.round(n.position.x), y: Math.round(n.position.y) } };
      }),
      edges: edges.map(e => ({ from: e.from, to: e.to })),
    };
  }
  function validateLocal() {
    if (!/^[A-Za-z0-9_-]{1,64}$/.test($('#wf-id').value.trim()))
      return '请填写工作流 ID（仅限字母、数字、下划线、连字符）';
    const start = startNode();
    if (!start) return '缺少开始节点，请添加「开始」节点';

    for (const n of nodes.values()) {
      const c = n.config;
      if (n.type === 'llm' && !String(c.outputVariable || '').trim()) return `节点「${n.name}」的输出变量名不能为空`;
      if (n.type === START_TYPE && c.mappings.some(m => !m.inputKey.trim() || !m.variable.trim()))
        return `节点「${n.name}」的变量映射存在空项`;
      if (n.type === 'alert' && n.config.variable && !upstreamVars(n.id).includes(n.config.variable))
        return `节点「${n.name}」指定的变量「${n.config.variable}」不在上游节点的输出中`;
      if (n.type === 'db') {
        const prefix = c.dbType === 'postgresql' ? 'jdbc:postgresql://' : 'jdbc:mysql://';
        if (!String(c.url || '').startsWith(prefix)) return `节点「${n.name}」的数据库地址应以 ${prefix} 开头`;
        if (!String(c.username || '').trim()) return `节点「${n.name}」的用户名不能为空`;
        if (!String(c.outputVariable || '').trim()) return `节点「${n.name}」的输出变量名不能为空`;
        if (c.inputVariable && !upstreamVars(n.id).includes(c.inputVariable))
          return `节点「${n.name}」指定的查询入参「${c.inputVariable}」不在上游节点的输出中`;
      }
    }
    // 所有节点必须能从开始节点到达
    const seen = new Set([start.id]), stack = [start.id];
    while (stack.length) {
      const cur = stack.pop();
      edges.forEach(e => { if (e.from === cur && !seen.has(e.to)) { seen.add(e.to); stack.push(e.to); } });
    }
    const lost = [...nodes.values()].find(n => !seen.has(n.id));
    if (lost) return `节点「${lost.name}」没有与开始节点连通`;
    return null;
  }

  /* ---------- 保存并编译 / 运行 ---------- */
  async function save() {
    const def = toJson();
    const res = await api(CFG.api, { method: 'POST', headers: { 'Content-Type': 'application/json' },
                                     body: JSON.stringify(def) });
    history.replaceState(null, '', `?id=${encodeURIComponent(def.id)}`);
    return res;
  }

  async function onSave() {
    if (running) return;
    const err = validateLocal();
    if (err) return setStatus(err, true);
    try { setStatus('编译中…'); await save(); setStatus('已保存，编译通过 ✓'); }
    catch (e) { setStatus('编译失败：' + e.message, true); logLine('✗ 编译失败：' + e.message, 'err'); }
  }

  /** 唯一的运行入口：由开始节点触发 */
  async function runWorkflow() {
    if (running) return setStatus('工作流正在运行', true);
    running = true;
    document.querySelectorAll('button').forEach(b => { if (!b.closest('dialog')) b.disabled = true; });
    try {
      const err = validateLocal(); if (err) throw new Error(err);
      setStatus('保存并编译中…');
      const saved = await save();

      // 输入参数仅在前端判断：开始节点有映射就要求逐项填写
      const keys = [...new Map(startNode().config.mappings.map(m => [m.inputKey, m])).values()];
      let inputs = {};
      if (keys.length > 0) {
        const v = await askParams(keys);
        if (v === null) { setStatus('已取消'); return; }
        inputs = v;
      }
      setStatus('运行中…');
      nodes.forEach((_, id) => setNodeStatus(id, ''));
      await streamRun(saved.id, inputs);
      setStatus('运行结束');
    } catch (e) {
      setStatus(e.message, true); logLine('✗ ' + e.message, 'err');
    } finally {
      running = false;
      document.querySelectorAll('button').forEach(b => { b.disabled = false; });
    }
  }

  /** 弹窗收集参数，全部必填；取消返回 null */
  function askParams(mappings) {
    return new Promise(resolve => {
      const dlg = $('#params-dialog'), form = $('#params-form');
      form.replaceChildren();
      const rows = mappings.map(m => {
        const ta = h('textarea', { rows: '2' });
        const err = h('div', { class: 'err' });
        form.append(h('div', { class: 'prow' },
          h('label', {}, `${m.inputKey}（→ 变量 ${m.variable}）`), ta, err));
        return { key: m.inputKey, ta, err };
      });
      $('#params-ok').onclick = () => {
        let ok = true; const values = {};
        rows.forEach(({ key, ta, err }) => {
          const v = ta.value.trim();
          ta.classList.toggle('bad', !v);
          err.textContent = v ? '' : '此项必填';
          if (!v) ok = false; else values[key] = v;
        });
        if (ok) { resolve(values); dlg.close(); }
      };
      $('#params-cancel').onclick = () => { resolve(null); dlg.close(); };
      dlg.onclose = () => resolve(null);     // Esc 关闭；已 resolve 时此调用无效
      dlg.showModal();
      rows[0].ta.focus();
    });
  }

  async function streamRun(id, inputs) {
    const res = await fetch(`${CFG.api}/${encodeURIComponent(id)}/run/stream`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(inputs) });
    if (!res.ok) {
      let m; try { m = (await res.json()).message; } catch (_) { /* ignore */ }
      throw new Error(m || `运行失败(${res.status})`);
    }
    const reader = res.body.getReader(), dec = new TextDecoder();
    let buf = '';
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      buf += dec.decode(value, { stream: true }).replace(/\r\n/g, '\n');
      let i;
      while ((i = buf.indexOf('\n\n')) >= 0) {
        const block = buf.slice(0, i); buf = buf.slice(i + 2);
        const line = block.split('\n').find(l => l.startsWith('data:'));
        if (line) handleEvent(JSON.parse(line.slice(5).trim()));
      }
    }
  }

  /* ---------- SSE 事件 → 画布状态与日志 ---------- */
  function logLine(text, cls = '') {
    logBox.append(h('div', { class: 'll ' + cls }, text));
    logBox.scrollTop = logBox.scrollHeight;
  }
  function ensurePre(id) {
    if (!outPre.has(id)) {
      const pre = h('pre');
      const nm = nodes.has(id) ? nodes.get(id).name : id;
      logBox.append(h('div', { class: 'out' }, h('b', {}, '▸ ' + nm), pre));
      outPre.set(id, pre);
    }
    return outPre.get(id);
  }
  function handleEvent(ev) {
    switch (ev.type) {
      case 'run_start':
        outPre.clear();
        logLine(`── 开始运行 ${ev.data.runId.slice(0, 8)} ──`, 'sep');
        break;
      case 'node_start': setNodeStatus(ev.nodeId, 'running'); ensurePre(ev.nodeId); break;
      case 'token': {
        const pre = ensurePre(ev.nodeId);
        pre.dataset.streamed = '1';
        pre.textContent += ev.data.delta;
        logBox.scrollTop = logBox.scrollHeight;
        break;
      }
      case 'alert': {
        const msg = ev.data.message;
        const pre = ensurePre(ev.nodeId);
        pre.dataset.streamed = '1';              // 避免 node_end 把内容覆盖成 {}
        pre.textContent = '🔔 ' + msg;
        setTimeout(() => window.alert(msg), 50); // 延迟一下，让节点状态先渲染出来再弹窗
        break;
      }
      case 'node_end': {
        setNodeStatus(ev.nodeId, 'done');
        const pre = ensurePre(ev.nodeId);
        if (!pre.dataset.streamed) pre.textContent = JSON.stringify(ev.data, null, 2);
        break;
      }
      case 'node_error':
        setNodeStatus(ev.nodeId, 'error');
        logLine(`✗ 节点 ${ev.nodeId} 失败：${ev.data.message}`, 'err');
        break;
      case 'run_end': logLine('✓ 运行完成：' + JSON.stringify(ev.data), 'ok'); break;
      case 'error': logLine('✗ 运行失败：' + ev.data.message, 'err'); break;
    }
  }

  /* ---------- 初始化 ---------- */
  function addNodeAtView(type) {
    const k = nodes.size % 6;
    const n = addNode(type, { x: wrap.scrollLeft + 40 + k * 36, y: wrap.scrollTop + 40 + k * 36 });
    if (n) select('node', n.id);
  }
  document.querySelectorAll('.palette button').forEach(b =>
    b.addEventListener('click', () => addNodeAtView(b.dataset.type)));
  $('#btn-save').addEventListener('click', onSave);
  $('#btn-clear-log').addEventListener('click', () => logBox.replaceChildren());

  const init = CFG.initial;
  if (init) {
    $('#wf-id').value = init.id || '';
    $('#wf-name').value = init.name || '';
    (init.nodes || []).forEach((d, i) =>
      addNode(d.type, d.position || { x: 60 + i * 260, y: 80 }, d));
    edges = (init.edges || []).filter(e => nodes.has(e.from) && nodes.has(e.to));
    renderEdges();
  } else {
    addNode(START_TYPE, { x: 60, y: 80 });     // 新建工作流默认带一个开始节点
  }
  renderProps();
})();