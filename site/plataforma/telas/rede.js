// Parceiros, credenciamento e inventário da rede (visão AACD).
import { get, post, query } from '../../comum/api.js';
import {
  h, mount, load, loading, table, pagination, badge, label, field, onSubmit, formDialog, toast, formatDateTime, fileLink, focusTitle,
  NOT_INFORMED, volumeText, plural,
} from '../../comum/interface.js';

const STATUSES = ['EM_ANALISE', 'PENDENCIAS', 'APROVADO', 'REJEITADO', 'SUSPENSO'];

export async function partners(view, ctx) {
  const q = ctx.query;
  const filters = h('form', { class: 'filters card', role: 'search' },
    h('div', { class: 'field grow' }, field({ label: 'Buscar por nome', name: 'q', type: 'search', value: q.get('q') })),
    field({ label: 'Credenciamento', name: 'status', type: 'select', value: q.get('status') || '',
      options: [{ value: '', label: 'Todos' }].concat(STATUSES.map((s) => ({ value: s, label: label(s) }))) }),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate('/parceiros' + query({ q: data.get('q'), status: data.get('status') })));
  const results = h('div', { 'aria-live': 'polite' });
  const shortcut = (status, text) => h('a', { class: 'btn btn-sm ' + ((q.get('status') || '') === status ? '' : 'btn-secondary'),
    href: '#/parceiros' + query({ status }), 'aria-current': (q.get('status') || '') === status ? 'page' : null, text });
  mount(view, h('h1', { text: 'Parceiros e credenciamento' }),
    h('p', { class: 'muted', text: 'A pré-verificação automática confere os dados e os requisitos da AACD, mas não aprova o cadastro. A equipe AACD pode registrar pendências. Aprovar, rejeitar e suspender cabe ao administrador ou ao responsável técnico.' }),
    h('nav', { class: 'actions section', 'aria-label': 'Atalhos de credenciamento' },
      shortcut('EM_ANALISE', 'Aguardando aprovação'), shortcut('PENDENCIAS', 'Com pendências'), shortcut('', 'Todos')),
    filters, results);
  await load(results, () => get('/api/partners' + query({ q: q.get('q'), status: q.get('status'), page: q.get('page') })), (r) => [
    table({ caption: 'Parceiros', rows: r.items,
      emptyTitle: q.get('status') === 'EM_ANALISE' ? 'Nenhum cadastro aguardando aprovação' : 'Nenhum parceiro encontrado', columns: [
      { label: 'Organização', render: (p) => h('a', { href: '#/parceiros/' + p.id, text: p.name }) },
      { label: 'Tipo', render: (p) => label(p.partnerType) },
      { label: 'Município', render: (p) => cityText(p.city, p.state) },
      { label: 'Cadastro em', render: (p) => formatDateTime(p.createdAt) },
      { label: 'Credenciamento', render: (p) => badge(p.accreditation.status) },
      { label: 'Pré-verificação', render: (p) => p.accreditation.precheck ? badge(p.accreditation.precheck.passed ? 'OK' : 'FALHA', p.accreditation.precheck.passed ? 'Sem falhas' : 'Com falhas') : 'Não calculada' },
      { label: 'Impressoras', render: (p) => String(p.printerCount) },
      { label: 'Aceitando trabalhos', render: (p) => p.availability && p.availability.accepting ? 'Sim' : 'Não' }] }),
    pagination(r, (page) => ctx.navigate('/parceiros' + query({ ...Object.fromEntries(q), page }))),
  ]);
}

export async function partnerDetail(view, ctx) {
  mount(view, loading());
  const p = await get('/api/partners/' + encodeURIComponent(ctx.params.id));
  drawPartner(view, ctx, p);
}

function drawPartner(view, ctx, p) {
  const acc = p.accreditation;
  const redraw = (u) => { drawPartner(view, ctx, u); focusTitle(view); };
  const decide = async (a) => {
    const updated = await formDialog({
      title: a.label, submitLabel: a.label, danger: ['REJECT', 'SUSPEND'].includes(a.action),
      intro: a.action === 'PENDENCY' ? 'Descreva o que o parceiro precisa corrigir ou enviar.' : 'A decisão fica registrada com seu nome, a data e a justificativa.',
      content: [field({ label: a.action === 'PENDENCY' ? 'Pendências' : 'Justificativa', name: 'justification', type: 'textarea', required: true, attrs: { minlength: 5, maxlength: 2000, rows: 4 } })],
      onSubmit: (data) => post(`/api/partners/${p.id}/accreditation/${a.action}`, { justification: data.get('justification') }),
    });
    if (updated) { toast('Decisão registrada.'); redraw(updated); }
  };
  const recheck = async () => { redraw(await post(`/api/partners/${p.id}/precheck`)); toast('Pré-verificação recalculada.'); };
  mount(view,
    h('p', { class: 'breadcrumb' }, h('a', { href: '#/parceiros', text: 'Parceiros' }), ' / ', p.name),
    h('div', { class: 'page-header' }, h('div', {}, h('h1', { text: p.name }),
      h('p', { class: 'actions' }, badge(acc.status), h('span', { text: `${label(p.partnerType)} · ${cityText(p.city, p.state)}` }),
        p.demo ? h('span', { class: 'badge badge-warning', 'data-symbol': '!', text: 'Dados fictícios' }) : null))),
    h('section', { class: 'card section' }, h('h2', { text: 'Decisão de credenciamento' }),
      acc.status === 'EM_ANALISE' ? h('p', { text: 'Confira os dados, as impressoras e os documentos abaixo antes de decidir. Ao aprovar, o parceiro passa a receber trabalhos e pode convidar a equipe.' }) : null,
      p.allowedActions.length ? h('div', { class: 'actions' }, p.allowedActions.map((a) => h('button', {
        type: 'button', class: 'btn' + (['REJECT', 'SUSPEND'].includes(a.action) ? ' btn-danger' : a.action === 'PENDENCY' ? ' btn-secondary' : ''),
        text: a.label, onclick: () => decide(a) })))
        : h('p', { class: 'muted', text: 'Nenhuma decisão disponível para o seu perfil nesta situação.' })),
    h('div', { class: 'grid-2' },
      h('section', { class: 'card' },
        h('div', { class: 'card-header' }, h('h2', { text: 'Pré-verificação automática' }),
          ctx.me.permissions.includes('ACCREDITATION_PENDENCY') ? h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Recalcular', onclick: recheck }) : null),
        h('p', { class: 'muted', text: p.precheckDisclaimer }),
        acc.precheck ? [h('p', { class: 'muted', text: 'Calculada em ' + formatDateTime(acc.precheck.at) }),
          h('ul', { class: 'checklist' }, acc.precheck.items.map((i) => h('li', {}, badge(i.level), ' ', h('strong', { text: i.rule + ': ' }), i.message)))] : h('p', { text: 'Ainda não calculada.' })),
      h('section', { class: 'card' }, h('h2', { text: 'Dados da organização' }),
        h('dl', { class: 'dl' },
          h('dt', { text: 'Responsável' }), h('dd', { text: (p.contact && p.contact.name) || NOT_INFORMED }),
          h('dt', { text: 'E-mail' }), h('dd', { text: (p.contact && p.contact.email) || NOT_INFORMED }),
          h('dt', { text: 'Telefone' }), h('dd', { text: (p.contact && p.contact.phone) || NOT_INFORMED }),
          h('dt', { text: 'Descrição' }), h('dd', { text: p.description || 'Sem descrição' }),
          h('dt', { text: 'Localização' }), h('dd', { text: p.location ? `${p.location.lat.toFixed(4)}, ${p.location.lng.toFixed(4)} (${p.location.source === 'INFORMADA' ? 'informada' : 'centro do município'})` : NOT_INFORMED }),
          h('dt', { text: 'Disponibilidade' }), h('dd', { text: availabilityText(p.availability) }),
          h('dt', { text: 'Trabalhos' }), h('dd', { text: `${plural(p.activeJobs, 'ativo', 'ativos')}, ${plural(p.completedJobs, 'concluído', 'concluídos')}` }),
          h('dt', { text: 'Equipe' }), h('dd', { text: p.team.map((u) => u.name + (u.orgManager ? ' (gestor)' : '') + (u.active ? '' : ' (inativo)')).join(', ') })))),
    h('section', { class: 'card section' }, h('h2', { text: 'Impressoras e materiais' }), printerTable(p.printers)),
    h('section', { class: 'card section' }, h('h2', { text: 'Documentação enviada' }),
      table({ caption: 'Documentos', rows: p.documents || [], emptyTitle: 'Nenhum documento enviado', columns: [
        { label: 'Arquivo', render: (d) => fileLink(d.fileId, d.name) }, { label: 'Descrição', render: (d) => d.description || 'Sem descrição' },
        { label: 'Enviado', render: (d) => `${d.uploadedByName}, ${formatDateTime(d.uploadedAt)}` }] })),
    h('section', { class: 'card section' }, h('h2', { text: 'Histórico de decisões' }),
      table({ caption: 'Decisões', rows: [...(acc.decisions || [])].reverse(), emptyTitle: 'Nenhuma decisão registrada', columns: [
        { label: 'Data', render: (d) => formatDateTime(d.at) }, { label: 'Decisão', render: (d) => d.label },
        { label: 'Situação', render: (d) => [badge(d.from), ' → ', badge(d.to)] }, { label: 'Por', render: (d) => d.byName },
        { label: 'Justificativa', render: (d) => d.justification || 'Sem justificativa' }] })));
}

function cityText(city, state) {
  return city ? `${city}${state ? '/' + state : ''}` : NOT_INFORMED;
}

function availabilityText(a) {
  if (!a) return NOT_INFORMED;
  const hours = a.weeklyHours != null ? `${a.weeklyHours} h por semana` : 'horas por semana não informadas';
  const lead = a.leadTimeDays != null ? `prazo típico de ${plural(a.leadTimeDays, 'dia', 'dias')}` : 'prazo típico não informado';
  return `${a.accepting ? 'Aceitando trabalhos' : 'Pausado'}, ${hours}, ${lead}`;
}

export function printerTable(printers, actions) {
  return table({ caption: 'Impressoras', rows: printers, emptyTitle: 'Nenhuma impressora cadastrada', columns: [
    { label: 'Nome', render: (x) => [x.name, x.model ? h('small', { class: 'muted', text: ' · ' + x.model }) : null] },
    { label: 'Tecnologia', render: (x) => x.technology },
    { label: 'Volume de impressão', render: (x) => volumeText(x.buildVolume) },
    { label: 'Materiais', render: (x) => (x.materials || []).join(', ') },
    { label: 'Situação', render: (x) => [badge(x.status), x.reservedFor ? [' ', h('span', { class: 'badge badge-info', 'data-symbol': '◷', text: 'Reservada' })] : null] },
    actions ? { label: 'Ações', render: actions } : null,
  ].filter(Boolean) });
}

export async function inventory(view, ctx) {
  const q = ctx.query;
  const catalog = await get('/api/public/catalog');
  const opt = (list, all) => [{ value: '', label: all }].concat(list.map((v) => ({ value: v, label: label(v) })));
  const filters = h('form', { class: 'filters card', role: 'search' },
    field({ label: 'Tecnologia', name: 'technology', type: 'select', value: q.get('technology') || '', options: opt(catalog.technologies, 'Todas') }),
    field({ label: 'Material', name: 'material', type: 'select', value: q.get('material') || '', options: opt(catalog.materials, 'Todos') }),
    field({ label: 'Situação', name: 'status', type: 'select', value: q.get('status') || '', options: opt(['DISPONIVEL', 'MANUTENCAO', 'INATIVA'], 'Todas') }),
    field({ label: 'Credenciamento', name: 'accreditation', type: 'select', value: q.get('accreditation') || '', options: opt(STATUSES, 'Todos') }),
    field({ label: 'Município', name: 'city', type: 'select', value: q.get('city') || '', options: opt(catalog.municipalities, 'Todos') }),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate('/rede' + query(Object.fromEntries(data))));
  const results = h('div', { 'aria-live': 'polite' });
  mount(view, h('h1', { text: 'Inventário da rede' }),
    h('p', { class: 'muted', text: 'Equipamentos, materiais, disponibilidade e localização dos parceiros. Impressoras reservadas estão comprometidas com uma demanda.' }),
    filters, results);
  const params = Object.fromEntries(['technology', 'material', 'status', 'accreditation', 'city', 'page'].map((k) => [k, q.get(k)]));
  await load(results, () => get('/api/network/printers' + query(params)), (r) => [
    h('div', { class: 'stats' },
      h('div', { class: 'stat' }, h('span', { class: 'stat-value', text: String(r.summary.available) }), h('span', { class: 'stat-label', text: 'Livres na rede' })),
      h('div', { class: 'stat' }, h('span', { class: 'stat-value', text: String(r.summary.reserved) }), h('span', { class: 'stat-label', text: 'Reservadas' })),
      h('div', { class: 'stat' }, h('span', { class: 'stat-value', text: String(r.summary.maintenance) }), h('span', { class: 'stat-label', text: 'Em manutenção' }))),
    table({ caption: 'Impressoras da rede', rows: r.items, emptyTitle: 'Nenhuma impressora com esses filtros', columns: [
      { label: 'Parceiro', render: (x) => h('a', { href: '#/parceiros/' + x.organizationId, text: x.organizationName }) },
      { label: 'Município', render: (x) => x.city || NOT_INFORMED },
      { label: 'Impressora', render: (x) => x.name },
      { label: 'Tecnologia', render: (x) => x.technology },
      { label: 'Materiais', render: (x) => (x.materials || []).join(', ') },
      { label: 'Volume de impressão', render: (x) => volumeText(x.buildVolume) },
      { label: 'Situação', render: (x) => [badge(x.status), x.reserved ? [' ', h('span', { class: 'badge badge-info', 'data-symbol': '◷', text: 'Reservada' })] : null] },
      { label: 'Credenciamento', render: (x) => badge(x.accreditationStatus) },
      { label: 'Disponibilidade', render: (x) => availabilityText({ accepting: x.accepting, weeklyHours: x.weeklyHours, leadTimeDays: x.leadTimeDays }) }] }),
    pagination(r, (page) => ctx.navigate('/rede' + query({ ...Object.fromEntries(q), page }))),
  ]);
}
