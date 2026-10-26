// Protocolos técnicos e arquivos homologados, com versões imutáveis após homologação.
import { get, post, put, del, upload, query } from '../../api.js';
import {
  h, mount, load, loading, table, pagination, badge, field, checkboxes, checkedValues, onSubmit, formDialog, confirmDialog,
  toast, formatDateTime, fileLink, bytes, intOrNull, alertBox, empty, focusTitle,
} from '../../ui.js';

export async function list(view, ctx) {
  const canManage = ctx.me.permissions.includes('PROTOCOL_MANAGE');
  const q = ctx.query;
  const filters = h('form', { class: 'filters card', role: 'search' },
    h('div', { class: 'field grow' }, field({ label: 'Buscar por código ou título', name: 'q', type: 'search', value: q.get('q') })),
    h('button', { class: 'btn', type: 'submit', text: 'Buscar' }));
  onSubmit(filters, async (data) => ctx.navigate('/protocolos' + query({ q: data.get('q') })));
  const create = async () => {
    const created = await formDialog({
      title: 'Novo protocolo técnico', submitLabel: 'Criar', intro: 'O protocolo nasce com a versão 1 em rascunho.',
      content: [
        field({ label: 'Código', name: 'code', required: true, hint: 'Letras maiúsculas, números e hífen. Ex.: PROT-ENCAIXE-MAO', attrs: { maxlength: 30, pattern: '[A-Z0-9][A-Z0-9-]{2,29}' } }),
        field({ label: 'Título', name: 'title', required: true, attrs: { maxlength: 160 } }),
        field({ label: 'Descrição', name: 'description', type: 'textarea', attrs: { maxlength: 2000, rows: 3 } })],
      onSubmit: (data) => post('/api/protocols', { code: data.get('code'), title: data.get('title'), description: data.get('description') }),
    });
    if (created) ctx.navigate('/protocolos/' + created.id);
  };
  const results = h('div', { 'aria-live': 'polite' });
  mount(view,
    h('div', { class: 'page-header' }, h('h1', { text: 'Protocolos e arquivos homologados' }),
      canManage ? h('button', { type: 'button', class: 'btn', text: '+ Novo protocolo', onclick: create }) : null),
    h('p', { class: 'muted', text: 'Requisitos técnicos e parâmetros definidos pelos responsáveis da AACD. Parâmetros sem valor ficam "pendentes de definição" e impedem a homologação da versão.' }),
    filters, results);
  await load(results, () => get('/api/protocols' + query({ q: q.get('q'), page: q.get('page') })), (r) => [
    table({ caption: 'Protocolos', rows: r.items, emptyTitle: 'Nenhum protocolo cadastrado', columns: [
      { label: 'Código', render: (p) => h('a', { href: '#/protocolos/' + p.id, text: p.code }) },
      { label: 'Título', render: (p) => p.title },
      { label: 'Versão vigente', render: (p) => p.currentVersion ? 'v' + p.currentVersion : 'Nenhuma homologada' },
      { label: 'Versões', render: (p) => p.versions.map((v) => [badge(v.status, `v${v.number} ${v.status.toLowerCase()}`), ' ']) }] }),
    pagination(r, (page) => ctx.navigate('/protocolos' + query({ q: q.get('q'), page }))),
  ]);
}

export async function detail(view, ctx) {
  mount(view, loading());
  const p = await get('/api/protocols/' + encodeURIComponent(ctx.params.id));
  const catalog = await get('/api/public/catalog');
  draw(view, ctx, p, catalog);
}

function draw(view, ctx, p, catalog) {
  const canManage = ctx.me.permissions.includes('PROTOCOL_MANAGE');
  const redraw = (u) => { draw(view, ctx, u, catalog); focusTitle(view); };
  const versions = [...p.versions].reverse();
  const hasDraft = p.versions.some((v) => v.status === 'RASCUNHO');
  mount(view,
    h('p', { class: 'breadcrumb' }, h('a', { href: '#/protocolos', text: 'Protocolos' }), ' / ', p.code),
    h('div', { class: 'page-header' },
      h('div', {}, h('h1', { text: `${p.code} — ${p.title}` }), p.description ? h('p', { class: 'muted', text: p.description }) : null),
      canManage && !hasDraft ? h('button', { type: 'button', class: 'btn', text: 'Criar nova versão', onclick: async () => {
        const u = await post(`/api/protocols/${p.id}/versions`);
        toast('Nova versão em rascunho criada a partir da última.');
        redraw(u);
      } }) : null),
    alertBox('info', null, h('p', { text: 'Demandas guardam uma cópia da versão usada. Homologar ou retirar versões não altera demandas já abertas.' })),
    versions.map((v) => versionCard(p, v, canManage, catalog, redraw)));
}

function versionCard(p, v, canManage, catalog, redraw) {
  const editing = canManage && v.status === 'RASCUNHO';
  const req = v.requirements || {};
  const section = h('section', { class: 'card section', 'aria-labelledby': `v${v.number}` },
    h('div', { class: 'card-header' }, h('h2', { id: `v${v.number}` }, `Versão ${v.number} `, badge(v.status)),
      editing ? h('div', { class: 'actions' },
        h('button', { type: 'button', class: 'btn', text: 'Homologar versão', onclick: () => homologate(p, v, redraw) })) : null,
      canManage && v.status === 'HOMOLOGADA' ? h('button', { type: 'button', class: 'btn btn-secondary', text: 'Retirar versão', onclick: () => retire(p, v, redraw) }) : null),
    v.status === 'HOMOLOGADA' ? h('p', { class: 'muted', text: `Homologada por ${v.homologatedByName} em ${formatDateTime(v.homologatedAt)}. Justificativa: ${v.justification}` }) : null,
    v.status === 'RETIRADA' ? h('p', { class: 'muted', text: `Retirada por ${v.retiredByName} em ${formatDateTime(v.retiredAt)}. Motivo: ${v.retireJustification}` }) : null,
    editing ? draftForm(p, v, catalog, redraw) : [
      h('p', {}, h('strong', { text: 'Requisitos: ' }),
        `tecnologia ${req.technology || 'não exigida'}; materiais ${(req.materials || []).join(', ') || 'não exigidos'}; volume mínimo ${req.minVolume ? `${req.minVolume.x}×${req.minVolume.y}×${req.minVolume.z} mm` : 'não exigido'}.`),
      paramTable(v.parameters || []),
      v.notes ? h('p', { class: 'muted', text: v.notes }) : null,
    ],
    h('h3', { text: 'Arquivos da versão' }),
    table({ caption: 'Arquivos', rows: v.files || [], emptyTitle: 'Nenhum arquivo nesta versão', columns: [
      { label: 'Arquivo', render: (f) => fileLink(f.fileId, f.name) },
      { label: 'SHA-256', render: (f) => h('span', { class: 'mono', title: f.sha256, text: f.sha256.slice(0, 16) + '…' }) },
      { label: 'Tamanho', render: (f) => bytes(f.size) },
      editing ? { label: 'Ações', render: (f) => h('button', { type: 'button', class: 'btn-link', text: 'Remover', onclick: async () => {
        if (!(await confirmDialog('Remover arquivo', `Remover ${f.name} desta versão em rascunho?`, 'Remover'))) return;
        redraw(await del(`/api/protocols/${p.id}/versions/${v.number}/files/${f.fileId}`));
      } }) } : null].filter(Boolean) }),
    editing ? h('p', {}, h('button', { type: 'button', class: 'btn btn-secondary', text: 'Enviar arquivo', onclick: async () => {
      const u = await formDialog({ title: 'Enviar arquivo para a versão ' + v.number, submitLabel: 'Enviar',
        content: [field({ label: 'Arquivo', name: 'file', type: 'file', required: true })],
        onSubmit: (data) => upload(`/api/protocols/${p.id}/versions/${v.number}/files`, data.get('file')) });
      if (u) { toast('Arquivo enviado.'); redraw(u); }
    } })) : null);
  return section;
}

function paramTable(params) {
  if (!params.length) return empty('Nenhum parâmetro definido');
  return table({ caption: 'Parâmetros', rows: params, columns: [
    { label: 'Parâmetro', render: (x) => x.name },
    { label: 'Valor', render: (x) => x.value ? [x.value, x.unit ? ' ' + x.unit : ''] : h('em', { text: 'Pendente de definição pelos responsáveis' }) },
    { label: 'Situação', render: (x) => badge(x.status) },
    { label: 'Notas', render: (x) => x.notes || '—' }] });
}

function draftForm(p, v, catalog, redraw) {
  const req = v.requirements || {};
  const vol = req.minVolume || {};
  const rows = h('div');
  let seq = 0;
  const addParam = (param = {}) => {
    const i = seq++;
    const block = h('fieldset', {}, h('legend', { text: param.name || 'Novo parâmetro' }),
      h('div', { class: 'row' },
        field({ label: 'Nome', name: `pname-${i}`, required: true, value: param.name, attrs: { maxlength: 120 } }),
        field({ label: 'Valor', name: `pvalue-${i}`, value: param.value, hint: 'Vazio = pendente de definição', attrs: { maxlength: 200 } }),
        field({ label: 'Unidade', name: `punit-${i}`, value: param.unit, attrs: { maxlength: 20 } })),
      field({ label: 'Notas', name: `pnotes-${i}`, value: param.notes, attrs: { maxlength: 500 } }),
      h('button', { type: 'button', class: 'btn-link', text: 'Remover parâmetro', onclick: () => block.remove() }));
    rows.append(block);
  };
  (v.parameters || []).forEach(addParam);
  const form = h('form', { novalidate: true },
    h('fieldset', {}, h('legend', { text: 'Requisitos de equipamento e material' }),
      field({ label: 'Tecnologia', name: 'technology', type: 'select', value: req.technology || '',
        options: [{ value: '', label: 'Não exigida' }].concat(catalog.technologies.map((t) => ({ value: t, label: t }))) }),
      checkboxes('Materiais exigidos', 'materials', catalog.materials, req.materials || []),
      h('div', { class: 'row' },
        field({ label: 'Volume mínimo X (mm)', name: 'x', type: 'number', value: vol.x, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Y (mm)', name: 'y', type: 'number', value: vol.y, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Z (mm)', name: 'z', type: 'number', value: vol.z, attrs: { min: 1, max: 5000 } }))),
    h('h3', { text: 'Parâmetros técnicos' }),
    h('p', { class: 'hint', text: 'Informe apenas valores definidos pelos responsáveis. Deixe vazio o que ainda não foi definido.' }),
    rows,
    h('p', {}, h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: '+ Adicionar parâmetro', onclick: () => addParam() })),
    field({ label: 'Notas da versão', name: 'notes', type: 'textarea', value: v.notes, attrs: { maxlength: 2000, rows: 2 } }),
    h('button', { type: 'submit', class: 'btn', text: 'Salvar rascunho' }));
  onSubmit(form, async (data) => {
    const parameters = [];
    for (let i = 0; i < seq; i++) {
      if (!form.querySelector(`[name="pname-${i}"]`)) continue;
      parameters.push({ name: data.get(`pname-${i}`), value: data.get(`pvalue-${i}`), unit: data.get(`punit-${i}`), notes: data.get(`pnotes-${i}`) });
    }
    const x = intOrNull(data.get('x')), y = intOrNull(data.get('y')), z = intOrNull(data.get('z'));
    const u = await put(`/api/protocols/${p.id}/versions/${v.number}`, {
      requirements: { technology: data.get('technology') || null, materials: checkedValues(form, 'materials'), ...(x || y || z ? { minVolume: { x, y, z } } : {}) },
      parameters, notes: data.get('notes'),
    });
    toast('Rascunho salvo.');
    redraw(u);
  });
  return form;
}

async function homologate(p, v, redraw) {
  const pending = (v.parameters || []).filter((x) => x.status !== 'DEFINIDO').map((x) => x.name);
  const u = await formDialog({
    title: `Homologar versão ${v.number}`, submitLabel: 'Homologar',
    intro: pending.length ? `Atenção: parâmetros pendentes impedem a homologação (${pending.join(', ')}). Salve o rascunho com os valores definidos antes.`
      : 'Depois de homologada, a versão não pode ser alterada. Mudanças exigem nova versão.',
    content: [field({ label: 'Justificativa', name: 'justification', type: 'textarea', required: true, attrs: { minlength: 5, maxlength: 2000, rows: 3 } })],
    onSubmit: (data) => post(`/api/protocols/${p.id}/versions/${v.number}/homologate`, { justification: data.get('justification') }),
  });
  if (u) { toast('Versão homologada.'); redraw(u); }
}

async function retire(p, v, redraw) {
  const u = await formDialog({
    title: `Retirar versão ${v.number}`, submitLabel: 'Retirar', danger: true,
    intro: 'Versões retiradas não podem ser usadas em novas demandas. Demandas existentes continuam vinculadas à cópia que já possuem.',
    content: [field({ label: 'Motivo', name: 'justification', type: 'textarea', required: true, attrs: { minlength: 5, maxlength: 2000, rows: 3 } })],
    onSubmit: (data) => post(`/api/protocols/${p.id}/versions/${v.number}/retire`, { justification: data.get('justification') }),
  });
  if (u) { toast('Versão retirada.'); redraw(u); }
}
