// Listagens de demandas (geral, produção, qualidade) e formulário de criação/edição.
import { get, post, put, query } from '../../comum/api.js';
import { h, mount, load, table, pagination, badge, formatDay, formatDateTime, field, checkboxes, checkedValues, onSubmit, intOrNull, isOverdue, toast } from '../../comum/interface.js';

function overdueBadge(d) {
  return isOverdue(d.dueDate, d.status) ? h('span', { class: 'badge badge-danger', 'data-symbol': '!', text: 'Atrasada' }) : null;
}

async function listView(view, ctx, { title, intro, basePath, fixed = {}, columns }) {
  const q = ctx.query;
  const options = await get('/api/demands/options');
  const filters = h('form', { class: 'filters card', role: 'search' },
    h('div', { class: 'field grow' }, field({ label: 'Buscar', name: 'q', type: 'search', value: q.get('q'), hint: 'Código, título ou parceiro' })),
    field({ label: 'Situação', name: 'status', type: 'select', value: q.get('status') || '',
      options: [{ value: '', label: 'Todas' }].concat(options.statuses) }),
    field({ label: 'Prioridade', name: 'priority', type: 'select', value: q.get('priority') || '',
      options: [{ value: '', label: 'Todas' }].concat(options.priorities) }),
    h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'overdue', checked: q.get('overdue') === 'true' }), 'Só atrasadas')),
    h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'pendingFiles', checked: q.get('pendingFiles') === 'true' }), 'Com arquivos a homologar')),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate(basePath + query({
    q: data.get('q'), status: data.get('status'), priority: data.get('priority'),
    overdue: data.get('overdue') ? 'true' : '', pendingFiles: data.get('pendingFiles') ? 'true' : '',
  })));
  const results = h('div', { 'aria-live': 'polite' });
  mount(view,
    h('div', { class: 'page-header' }, h('h1', { text: title }),
      ctx.me.permissions.includes('DEMAND_EDIT') ? h('a', { class: 'btn', href: '#/demandas/nova', text: '+ Nova demanda' }) : null),
    intro ? h('p', { class: 'muted', text: intro }) : null, filters, results);
  const params = { q: q.get('q'), status: q.get('status'), priority: q.get('priority'), overdue: q.get('overdue'),
    pendingFiles: q.get('pendingFiles'), page: q.get('page'), ...fixed };
  await load(results, () => get('/api/demands' + query(params)), (r) => [
    table({ caption: title, rows: r.items, columns, emptyTitle: 'Nenhuma demanda encontrada', emptyText: 'Ajuste os filtros ou crie uma nova demanda.' }),
    pagination(r, (page) => ctx.navigate(basePath + query({ ...Object.fromEntries(q), page }))),
  ]);
}

const code = { label: 'Código', render: (d) => h('a', { class: 'nowrap', href: '#/demandas/' + d.id, text: d.code }) };
const titleCol = { label: 'Título', render: (d) => d.title };
const status = { label: 'Situação', render: (d) => badge(d.status, d.statusLabel) };
const priority = { label: 'Prioridade', render: (d) => badge(d.priority, d.priorityLabel) };
const due = { label: 'Prazo', render: (d) => [formatDay(d.dueDate), ' ', overdueBadge(d)] };
const partner = { label: 'Parceiro', render: (d) => d.assignedOrgName || 'Nenhum' };

export function list(view, ctx) {
  return listView(view, ctx, {
    title: 'Demandas', basePath: '/demandas',
    columns: [code, titleCol, priority, status, due, partner, { label: 'Protocolo', render: (d) => d.protocol ? `${d.protocol.code} v${d.protocol.version}` : 'Não selecionado' }],
  });
}

export function production(view, ctx) {
  return listView(view, ctx, {
    title: 'Produção e acompanhamento', basePath: '/producao', fixed: { view: 'producao' },
    intro: 'Trabalhos em mãos de parceiros: aguardando aceite, atribuídos, em produção, aguardando inspeção ou em retrabalho.',
    columns: [code, titleCol, status, partner, due, { label: 'Ciclo', render: (d) => String(d.productionCycle || 0) },
      { label: 'Atualizado', render: (d) => formatDateTime(d.updatedAt) }],
  });
}

export function quality(view, ctx) {
  return listView(view, ctx, {
    title: 'Qualidade e validação', basePath: '/qualidade', fixed: { view: 'qualidade' },
    intro: 'Peças aguardando inspeção, em retrabalho, reprovadas ou aprovadas aguardando entrega. Abra a demanda para registrar a inspeção.',
    columns: [code, titleCol, status, partner, { label: 'Ciclo de produção', render: (d) => String(d.productionCycle || 0) }, due],
  });
}

// ---- Formulário ------------------------------------------------------------------------------

async function demandForm(view, ctx, existing) {
  const [options, catalog] = await Promise.all([get('/api/demands/options'), get('/api/public/catalog')]);
  const req = (existing && existing.requirements) || {};
  const vol = req.minVolume || {};
  const selectedProtocol = existing && existing.protocol ? `${existing.protocol.protocolId}|${existing.protocol.version}` : '';
  const protocolOptions = [{ value: '', label: options.protocols.length ? 'Selecione (obrigatório para abrir)' : 'Nenhum protocolo homologado disponível' }]
    .concat(options.protocols.map((p) => ({ value: `${p.protocolId}|${p.version}`, label: `${p.code} v${p.version}: ${p.title}` })));
  if (selectedProtocol && !protocolOptions.some((o) => o.value === selectedProtocol)) {
    protocolOptions.push({ value: selectedProtocol, label: `${existing.protocol.code} v${existing.protocol.version}: versão atual desta demanda (retirada para novas demandas)` });
  }
  const form = h('form', { class: 'card', novalidate: true },
    field({ label: 'Título', name: 'title', required: true, value: existing?.title, attrs: { maxlength: 160 } }),
    field({ label: 'Descrição técnica', name: 'technicalDescription', type: 'textarea', required: true, value: existing?.technicalDescription,
      hint: 'Descreva a peça e os requisitos técnicos. Não inclua nome, CPF ou dados clínicos do paciente.', attrs: { maxlength: 4000, minlength: 10 } }),
    h('div', { class: 'row' },
      field({ label: 'Quantidade', name: 'quantity', type: 'number', required: true, value: existing?.quantity ?? 1, attrs: { min: 1, max: 500 } }),
      field({ label: 'Prioridade', name: 'priority', type: 'select', required: true, value: existing?.priority || 'MEDIA', options: options.priorities }),
      field({ label: 'Prazo', name: 'dueDate', type: 'date', value: existing?.dueDate, hint: 'Obrigatório para abrir a demanda.' })),
    field({ label: 'Referência interna do paciente', name: 'patientRef', value: existing?.patientRef,
      hint: 'Somente o identificador interno da AACD (letras, números, - . _). Nunca nome, CPF ou dado clínico. Não é exibido a parceiros.', attrs: { maxlength: 40 } }),
    field({ label: 'Protocolo técnico (versão homologada)', name: 'protocol', type: 'select', value: selectedProtocol, options: protocolOptions }),
    h('fieldset', {},
      h('legend', { text: 'Requisitos de equipamento e material' }),
      h('p', { class: 'hint', text: 'Campos vazios herdam os requisitos do protocolo ao abrir a demanda.' }),
      field({ label: 'Tecnologia', name: 'requirements.technology', type: 'select', value: req.technology || '',
        options: [{ value: '', label: 'Herdar do protocolo' }].concat(catalog.technologies.map((t) => ({ value: t, label: t }))) }),
      checkboxes('Materiais exigidos', 'requirements.materials', catalog.materials, req.materials || []),
      h('div', { class: 'row' },
        field({ label: 'Volume mínimo X (mm)', name: 'requirements.minVolume.x', type: 'number', value: vol.x, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Y (mm)', name: 'requirements.minVolume.y', type: 'number', value: vol.y, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Z (mm)', name: 'requirements.minVolume.z', type: 'number', value: vol.z, attrs: { min: 1, max: 5000 } }))),
    field({ label: 'Notas internas da AACD', name: 'internalNotes', type: 'textarea', value: existing?.internalNotes,
      hint: 'Visíveis só à AACD. Não inclua dados pessoais.', attrs: { maxlength: 2000, rows: 3 } }),
    h('div', { class: 'actions' },
      h('button', { class: 'btn', type: 'submit', text: existing ? 'Salvar alterações' : 'Criar rascunho' }),
      h('a', { class: 'btn btn-secondary', href: existing ? '#/demandas/' + existing.id : '#/demandas', text: 'Cancelar' })));

  onSubmit(form, async (data) => {
    const [protocolId, protocolVersion] = (data.get('protocol') || '').split('|');
    const x = intOrNull(data.get('requirements.minVolume.x')), y = intOrNull(data.get('requirements.minVolume.y')), z = intOrNull(data.get('requirements.minVolume.z'));
    const body = {
      title: data.get('title'), technicalDescription: data.get('technicalDescription'), quantity: intOrNull(data.get('quantity')),
      priority: data.get('priority'), dueDate: data.get('dueDate') || null, patientRef: data.get('patientRef'),
      protocolId: protocolId || null, protocolVersion: protocolVersion ? Number(protocolVersion) : null,
      requirements: {
        technology: data.get('requirements.technology') || null,
        materials: checkedValues(form, 'requirements.materials'),
        ...(x || y || z ? { minVolume: { x, y, z } } : {}),
      },
      internalNotes: data.get('internalNotes'),
    };
    const saved = existing ? await put('/api/demands/' + existing.id, body) : await post('/api/demands', body);
    toast(existing ? 'Demanda atualizada.' : `Rascunho ${saved.code} criado. Envie os arquivos de fabricação.`);
    ctx.navigate('/demandas/' + saved.id);
  });

  mount(view,
    h('p', { class: 'breadcrumb' }, h('a', { href: '#/demandas', text: 'Demandas' }), existing ? [' / ', h('a', { href: '#/demandas/' + existing.id, text: existing.code })] : null),
    h('h1', { text: existing ? `Editar ${existing.code}` : 'Nova demanda' }),
    existing ? null : h('p', { class: 'muted', text: 'A demanda nasce como rascunho. Para abri-la são necessários prazo, protocolo homologado e ao menos um arquivo de fabricação homologado.' }),
    form);
}

export function create(view, ctx) { return demandForm(view, ctx, null); }

export async function edit(view, ctx) {
  const d = await get('/api/demands/' + encodeURIComponent(ctx.params.id));
  return demandForm(view, ctx, d);
}
