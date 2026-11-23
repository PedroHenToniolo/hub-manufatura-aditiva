// Detalhe da demanda: mesma tela para AACD e parceiro; o servidor decide o que cada um recebe.
import { get, post, upload } from '../../comum/api.js';
import {
  h, mount, loading, errorState, alertBox, badge, label, table, formatDay, formatDateTime, bytes, fileLink,
  field, formDialog, toast, isOverdue, empty, focusTitle, NOT_INFORMED, volumeText,
} from '../../comum/interface.js';
import { runAction } from './acoes-demanda.js';

export async function render(view, ctx) {
  mount(view, loading('Carregando demanda…'));
  const demand = await get('/api/demands/' + encodeURIComponent(ctx.params.id));
  draw(view, ctx, demand);
}

function draw(view, ctx, d) {
  const aacd = ctx.me.permissions.includes('DEMAND_VIEW');
  const redraw = (updated) => { if (updated) { draw(view, ctx, updated); focusTitle(view); } };
  const editable = ['RASCUNHO', 'ABERTA'].includes(d.status);
  mount(view,
    h('p', { class: 'breadcrumb' }, aacd ? h('a', { href: '#/demandas', text: 'Demandas' }) : h('a', { href: '#/trabalhos', text: 'Solicitações e trabalhos' }), ' / ', d.code),
    h('div', { class: 'page-header' },
      h('div', {},
        h('h1', { text: `${d.code}: ${d.title}` }),
        h('p', { class: 'actions' }, badge(d.status || 'CANCELADA', d.statusLabel), badge(d.priority, 'Prioridade ' + (d.priorityLabel || '').toLowerCase()),
          h('span', { text: 'Prazo: ' + formatDay(d.dueDate) }),
          isOverdue(d.dueDate, d.status) ? h('span', { class: 'badge badge-danger', 'data-symbol': '!', text: 'Atrasada' }) : null,
          d.demo ? h('span', { class: 'badge badge-warning', 'data-symbol': '!', text: 'Dados fictícios' }) : null)),
      aacd && editable && ctx.me.permissions.includes('DEMAND_EDIT') ? h('a', { class: 'btn btn-secondary', href: `#/demandas/${d.id}/editar`, text: 'Editar dados' }) : null),
    nextSteps(d, aacd, redraw),
    h('div', { class: 'grid-2' }, requirements(d, aacd), protocolSection(d)),
    filesSection(d, ctx, aacd, redraw),
    aacd && d.status === 'ABERTA' && ctx.me.permissions.includes('MATCHING_VIEW') ? matchingSection(d, redraw) : null,
    assignmentsSection(d, aacd),
    productionSection(d, ctx, aacd, redraw),
    inspectionsSection(d, ctx, redraw),
    d.delivery ? h('section', { class: 'card section' }, h('h2', { text: 'Entrega' }), h('dl', { class: 'dl' },
      h('dt', { text: 'Data' }), h('dd', { text: formatDay(d.delivery.deliveredOn) }),
      h('dt', { text: 'Destino' }), h('dd', { text: d.delivery.destination }),
      h('dt', { text: 'Registrada por' }), h('dd', { text: `${d.delivery.registeredByName} em ${formatDateTime(d.delivery.at)}` }),
      d.delivery.notes ? [h('dt', { text: 'Observações' }), h('dd', { text: d.delivery.notes })] : null)) : null,
    occurrencesSection(d, ctx, aacd, redraw),
    historySection(d));
}

function nextSteps(d, aacd, redraw) {
  const actions = d.allowedActions || [];
  const blockers = d.openBlockers || d.assignBlockers || [];
  const buttons = actions.filter((a) => a.action !== 'ASSIGN').map((a) => h('button', {
    type: 'button', class: 'btn' + (['CANCEL', 'REJECT', 'REFUSE', 'RETURN', 'WITHDRAW'].includes(a.action) ? ' btn-secondary' : ''),
    text: a.label, onclick: async () => redraw(await runAction(d, a)),
  }));
  if (actions.some((a) => a.action === 'ASSIGN')) {
    buttons.unshift(h('a', { class: 'btn', href: '#matching', text: 'Escolher parceiro e atribuir', onclick: (e) => {
      e.preventDefault();
      document.getElementById('matching')?.querySelector('button, h2')?.focus();
    } }));
  }
  return h('section', { class: 'card section', 'aria-labelledby': 'next-title' },
    h('h2', { id: 'next-title', text: 'Próximos passos' }),
    d.protocolUpdate ? alertBox('info', 'Nova versão de protocolo', h('p', { text: d.protocolUpdate.message })) : null,
    blockers.length ? alertBox('warning', d.status === 'RASCUNHO' ? 'Para abrir a demanda falta:' : 'Para atribuir falta:', h('ul', {}, blockers.map((b) => h('li', { text: b })))) : null,
    buttons.length ? h('div', { class: 'actions' }, buttons)
      : h('p', { class: 'muted', text: aacd ? 'Nenhuma ação disponível para o seu perfil nesta situação.' : 'Nenhuma ação pendente para sua organização.' }));
}

function requirements(d, aacd) {
  const r = d.requirements || {};
  const v = r.minVolume;
  return h('section', { class: 'card' }, h('h2', { text: 'Requisitos' }),
    h('dl', { class: 'dl' },
      h('dt', { text: 'Descrição técnica' }), h('dd', { text: d.technicalDescription }),
      h('dt', { text: 'Quantidade' }), h('dd', { text: String(d.quantity) }),
      h('dt', { text: 'Tecnologia' }), h('dd', { text: r.technology || 'Herdada do protocolo' }),
      h('dt', { text: 'Materiais' }), h('dd', { text: (r.materials || []).join(', ') || 'Herdados do protocolo' }),
      h('dt', { text: 'Volume mínimo' }), h('dd', { text: volumeText(v, 'Herdado do protocolo') }),
      aacd ? [
        h('dt', { text: 'Ref. interna do paciente' }), h('dd', { text: d.patientRef || NOT_INFORMED }),
        h('dt', { text: 'Responsável AACD' }), h('dd', { text: d.responsibleName || NOT_INFORMED }),
        h('dt', { text: 'Parceiro atual' }), h('dd', { text: d.assignedOrgName || 'Nenhum' }),
        h('dt', { text: 'Notas internas' }), h('dd', { text: d.internalNotes || 'Nenhuma' }),
      ] : null));
}

function protocolSection(d) {
  const p = d.protocol;
  if (!p) return h('section', { class: 'card' }, h('h2', { text: 'Protocolo técnico' }), empty('Protocolo não selecionado', 'Selecione uma versão homologada ao editar a demanda.'));
  const snap = p.snapshot;
  return h('section', { class: 'card' }, h('h2', { text: 'Protocolo técnico' }),
    h('p', {}, h('strong', { text: `${p.code} v${p.version}` }), p.title ? ': ' + p.title : ''),
    snap ? [
      h('p', { class: 'muted', text: `Versão congelada nesta demanda em ${formatDateTime(snap.frozenAt)}. Homologada por ${snap.homologatedByName || NOT_INFORMED}.` }),
      table({ caption: 'Parâmetros autorizados', rows: snap.parameters || [], emptyTitle: 'Sem parâmetros', columns: [
        { label: 'Parâmetro', render: (x) => x.name },
        { label: 'Valor', render: (x) => x.value ? [x.value, x.unit ? ' ' + x.unit : ''] : 'Pendente de definição' },
        { label: 'Situação', render: (x) => badge(x.status) }] }),
      (snap.files || []).length ? [h('h3', { text: 'Arquivos do protocolo' }), h('ul', {}, snap.files.map((f) => h('li', {}, fileLink(f.fileId, f.name), ' ', h('small', { class: 'mono', text: 'sha256 ' + f.sha256.slice(0, 16) + '…' }))))] : null,
    ] : h('p', { class: 'muted', text: 'A versão será congelada quando a demanda for aberta.' }));
}

function filesSection(d, ctx, aacd, redraw) {
  const canUpload = aacd && ctx.me.permissions.includes('DEMAND_EDIT') && ['RASCUNHO', 'ABERTA'].includes(d.status);
  const canHomologate = ctx.me.permissions.includes('FILE_HOMOLOGATE') && ['RASCUNHO', 'ABERTA'].includes(d.status);
  const rows = d.files || [];
  const columns = [
    { label: 'Arquivo', render: (f) => fileLink(f.fileId, f.name) },
    { label: 'Versão', render: (f) => 'v' + f.version },
    aacd ? { label: 'Situação', render: (f) => badge(f.status) } : null,
    { label: 'SHA-256', render: (f) => h('span', { class: 'mono', title: f.sha256, text: f.sha256.slice(0, 16) + '…' }) },
    { label: 'Tamanho', render: (f) => bytes(f.size) },
    aacd ? { label: 'Envio', render: (f) => `${f.uploadedByName || NOT_INFORMED}, ${formatDateTime(f.uploadedAt)}` } : null,
    aacd ? { label: 'Homologação', render: (f) => homologationCell(f, canHomologate, () => homologate(d, f, redraw)) } : null,
  ].filter(Boolean);
  return h('section', { class: 'card section' },
    h('div', { class: 'card-header' }, h('h2', { text: aacd ? 'Arquivos de fabricação' : 'Arquivos autorizados para este trabalho' }),
      canUpload ? h('button', { type: 'button', class: 'btn btn-secondary', text: 'Enviar arquivo ou nova versão', onclick: () => uploadFile(d, redraw) }) : null),
    aacd ? h('p', { class: 'muted', text: 'Um arquivo enviado com o mesmo nome vira nova versão, e a anterior fica marcada como substituída. Cada versão precisa ser homologada pelo responsável técnico.' })
      : h('p', { class: 'muted', text: 'Use exatamente estas versões. O SHA-256 permite conferir se o arquivo baixado está íntegro.' }),
    table({ caption: 'Arquivos', rows, columns, emptyTitle: 'Nenhum arquivo enviado', emptyText: aacd ? 'Envie o arquivo fatiado desta demanda para homologação.' : null }));
}

function homologationCell(f, canHomologate, onHomologate) {
  if (f.homologatedAt) return `${f.homologatedByName}, ${formatDateTime(f.homologatedAt)}`;
  if (f.status === 'SUBSTITUIDO') return 'Substituído antes da homologação';
  return canHomologate ? h('button', { type: 'button', class: 'btn btn-sm', text: 'Homologar', onclick: onHomologate })
    : 'Aguardando o responsável técnico';
}

async function uploadFile(d, redraw) {
  const names = [...new Set((d.files || []).filter((f) => f.status !== 'SUBSTITUIDO').map((f) => f.name))];
  const result = await formDialog({
    title: 'Enviar arquivo de fabricação', submitLabel: 'Enviar',
    intro: 'Arquivos permitidos e limite de tamanho seguem as configurações da plataforma.',
    content: [
      field({ label: 'Arquivo', name: 'file', type: 'file', required: true }),
      field({ label: 'Nome lógico (para versionar)', name: 'name', hint: names.length ? 'Para criar nova versão, repita o nome: ' + names.join(', ') : 'Deixe vazio para usar o nome do arquivo.', attrs: { maxlength: 120, list: 'nomes-arquivos' } }),
      h('datalist', { id: 'nomes-arquivos' }, names.map((n) => h('option', { value: n }))),
    ],
    onSubmit: (data) => upload(`/api/demands/${d.id}/files`, data.get('file'), { name: data.get('name') }),
  });
  if (result) { toast('Arquivo enviado. Aguarda homologação.'); redraw(result); }
}

async function homologate(d, f, redraw) {
  const result = await formDialog({
    title: `Homologar ${f.name} v${f.version}`, submitLabel: 'Homologar',
    intro: `Confirme que esta versão (SHA-256 ${f.sha256.slice(0, 16)}…) foi conferida e está autorizada para fabricação.`,
    content: [field({ label: 'Observação', name: 'note', type: 'textarea', attrs: { maxlength: 1000, rows: 2 } })],
    onSubmit: (data) => post(`/api/demands/${d.id}/files/${f.fileId}/homologate`, { note: data.get('note') }),
  });
  if (result) { toast('Arquivo homologado.'); redraw(result); }
}

function matchingSection(d, redraw) {
  const body = h('div');
  const canAssign = (d.allowedActions || []).some((a) => a.action === 'ASSIGN');
  const section = h('section', { class: 'card section', id: 'matching', 'aria-labelledby': 'matching-title' },
    h('div', { class: 'card-header' }, h('h2', { id: 'matching-title', tabindex: '-1', text: 'Correspondência e distribuição' }),
      h('button', { type: 'button', class: 'btn btn-secondary', text: 'Atualizar recomendação', onclick: () => loadMatches() })),
    body);

  async function loadMatches() {
    mount(body, loading('Calculando candidatos…'));
    try {
      const m = await get(`/api/demands/${d.id}/matches`);
      const c = m.criteria;
      mount(body,
        alertBox('info', null, h('p', { text: m.note })),
        h('p', { class: 'muted', text: `Critérios obrigatórios: tecnologia ${c.technology || 'qualquer'}; materiais ${(c.materials || []).join(', ') || 'quaisquer'}; volume mínimo ${c.minVolume || 'não exigido'}. Ponto de entrega: ${m.deliveryPoint}. Pesos: disponibilidade ${m.weights.availability}, prazo ${m.weights.deadline}, proximidade ${m.weights.proximity}, carga ${m.weights.load}.` }),
        m.ranked.length ? m.ranked.map((r) => candidate(r, canAssign, d, redraw))
          : alertBox('warning', 'Nenhum candidato compatível', h('p', { text: 'Nenhuma impressora atende a todos os critérios obrigatórios agora. Veja os motivos abaixo, revise os requisitos ou aguarde até uma impressora compatível ficar livre.' })),
        h('details', { class: 'section' },
          h('summary', { text: `Não elegíveis (${m.excludedTotal})` }),
          table({ caption: 'Candidatos excluídos', rows: m.excluded, emptyTitle: 'Nenhum excluído', columns: [
            { label: 'Parceiro', render: (x) => x.organizationName },
            { label: 'Impressora', render: (x) => x.printerName },
            { label: 'Motivos', render: (x) => h('ul', {}, x.reasons.map((r) => h('li', { text: r }))) }] })));
    } catch (err) {
      mount(body, errorState(err, loadMatches));
    }
  }
  loadMatches();
  return section;
}

function candidate(r, canAssign, d, redraw) {
  return h('article', { class: 'candidate', 'aria-label': `${r.position}º ${r.organizationName}` },
    h('div', { class: 'candidate-head' },
      h('h3', {}, `${r.position}º lugar: ${r.organizationName}`, h('small', { text: ` · ${r.printerName} · ${r.city || 'município não informado'}` })),
      h('span', { class: 'score', text: `${r.score} pontos` })),
    h('p', { class: 'muted', text: 'Atende: ' + r.mandatory.join('; ') + '.' }),
    h('ul', { class: 'criteria' }, r.breakdown.map((b) => h('li', {},
      h('strong', { text: `${b.label} (peso ${b.weight}): ` }), `${Math.round(b.value * 100)}%. ${b.explanation}`,
      meter(b.value)))),
    canAssign ? h('div', { class: 'actions' }, h('button', { type: 'button', class: 'btn', text: 'Atribuir a este parceiro',
      onclick: async () => redraw(await assign(d, r)) })) : null);
}

/** Barra decorativa; o percentual já está no texto. Largura via CSSOM (permitido pela CSP). */
function meter(value) {
  const fill = h('span');
  fill.style.width = Math.round(value * 100) + '%';
  return h('span', { class: 'meter', 'aria-hidden': 'true' }, fill);
}

async function assign(d, r) {
  return formDialog({
    title: `Atribuir a ${r.organizationName}`, submitLabel: 'Atribuir e solicitar aceite',
    intro: `A impressora "${r.printerName}" será reservada para esta demanda. O trabalho só começa após o aceite do parceiro.`,
    content: [field({ label: 'Observação para o registro', name: 'note', type: 'textarea', attrs: { maxlength: 1000, rows: 2 } })],
    onSubmit: async (data) => {
      const updated = await post(`/api/demands/${d.id}/actions/ASSIGN`, { printerId: r.printerId, note: data.get('note') });
      toast('Demanda atribuída. Aguardando aceite do parceiro.');
      return updated;
    },
  });
}

function assignmentsSection(d, aacd) {
  const list = d.assignments || (d.assignment ? [d.assignment] : []);
  if (!list.length) return null;
  const response = (a) => !a.response ? 'Aguardando' : a.response.accepted ? `Aceita por ${a.response.byName} em ${formatDateTime(a.response.at)}`
    : `Recusada por ${a.response.byName}: ${a.response.justification}`;
  return h('section', { class: 'card section' }, h('h2', { text: aacd ? 'Atribuições' : 'Atribuição à sua organização' }),
    table({ caption: 'Atribuições', rows: list, columns: [
      aacd ? { label: 'Parceiro', render: (a) => a.organizationName } : null,
      { label: 'Impressora', render: (a) => a.printerName },
      aacd ? { label: 'Recomendação', render: (a) => a.recommendation ? `${a.recommendation.position}º de ${a.recommendation.totalCandidates} (${a.recommendation.score} pontos)` : NOT_INFORMED } : null,
      { label: 'Atribuída por', render: (a) => `${a.assignedByName}, ${formatDateTime(a.assignedAt)}` },
      { label: 'Protocolo e arquivos', render: (a) => `${a.protocol.code} v${a.protocol.version}; ` + (a.files || []).map((f) => `${f.name} v${f.version}`).join(', ') },
      { label: 'Resposta', render: response },
      { label: 'Encerramento', render: (a) => a.endedAt ? `${label(a.endReason)} em ${formatDateTime(a.endedAt)}` : 'Em andamento' },
    ].filter(Boolean) }));
}

function productionSection(d, ctx, aacd, redraw) {
  const reports = d.productionReports || [];
  const evidence = (d.evidence || []).filter((e) => e.kind === 'PRODUCAO');
  const canUpload = !aacd && d.status === 'EM_PRODUCAO';
  if (!reports.length && !evidence.length && !canUpload) return null;
  return h('section', { class: 'card section' },
    h('div', { class: 'card-header' }, h('h2', { text: 'Produção' }),
      canUpload ? h('button', { type: 'button', class: 'btn btn-secondary', text: 'Anexar evidência de produção', onclick: () => evidenceDialog(d, 'PRODUCAO', redraw) }) : null),
    table({ caption: 'Relatórios de produção', rows: reports, emptyTitle: 'Nenhum relatório de produção ainda', columns: [
      { label: 'Ciclo', render: (r) => String(r.cycle) },
      { label: 'Registrado por', render: (r) => `${r.byName}, ${formatDateTime(r.at)}` },
      { label: 'Impressora', render: (r) => r.printerName },
      { label: 'Qtd.', render: (r) => String(r.quantityProduced) },
      { label: 'Lote', render: (r) => r.materialLot || NOT_INFORMED },
      { label: 'Observações', render: (r) => r.notes || 'Nenhuma' }] }),
    evidenceList(evidence));
}

function inspectionsSection(d, ctx, redraw) {
  const inspections = d.inspections || [];
  const evidence = (d.evidence || []).filter((e) => e.kind === 'INSPECAO');
  const canUpload = ctx.me.permissions.includes('INSPECTION_RECORD') && d.status === 'AGUARDANDO_INSPECAO';
  if (!inspections.length && !canUpload) return null;
  return h('section', { class: 'card section' },
    h('div', { class: 'card-header' }, h('h2', { text: 'Qualidade e validação' }),
      canUpload ? h('button', { type: 'button', class: 'btn btn-secondary', text: 'Anexar evidência de inspeção', onclick: () => evidenceDialog(d, 'INSPECAO', redraw) }) : null),
    canUpload ? alertBox('info', null, h('p', { text: 'A plataforma registra a decisão do responsável técnico; ela não certifica automaticamente a peça. Anexe as evidências antes de aprovar.' })) : null,
    evidenceList(evidence),
    inspections.length ? inspections.map((i) => h('article', { class: 'candidate' },
      h('div', { class: 'candidate-head' }, h('h3', { text: `Ciclo ${i.cycle}, ${formatDateTime(i.at)}` }), badge(i.result)),
      h('p', {}, h('strong', { text: 'Responsável: ' }), i.inspectorName, ' · ', h('strong', { text: 'Justificativa: ' }), i.justification),
      table({ caption: 'Checklist', rows: i.checklist || [], emptyTitle: 'Sem itens', columns: [
        { label: 'Item', render: (c) => c.item }, { label: 'Observado', render: (c) => c.observed || NOT_INFORMED }, { label: 'Resultado', render: (c) => badge(c.result) }] }),
      (i.files || []).length ? h('p', { class: 'muted', text: 'Arquivos inspecionados: ' + i.files.map((f) => `${f.name} v${f.version}`).join(', ') }) : null))
      : h('p', { class: 'muted', text: 'Nenhuma inspeção registrada ainda.' }));
}

function evidenceList(list) {
  if (!list.length) return null;
  return h('div', { class: 'section' }, h('h3', { text: 'Evidências' }),
    h('ul', {}, list.map((e) => h('li', {}, fileLink(e.fileId, e.name), ` (ciclo ${e.cycle}, ${e.uploadedByName}, ${formatDateTime(e.uploadedAt)})`,
      e.description ? `: ${e.description}` : ''))));
}

async function evidenceDialog(d, kind, redraw) {
  const result = await formDialog({
    title: kind === 'PRODUCAO' ? 'Anexar evidência de produção' : 'Anexar evidência de inspeção', submitLabel: 'Anexar',
    intro: 'Fotos, relatórios ou medições. Não inclua imagens que identifiquem pacientes.',
    content: [field({ label: 'Arquivo', name: 'file', type: 'file', required: true }),
      field({ label: 'Descrição', name: 'description', attrs: { maxlength: 300 } })],
    onSubmit: (data) => upload(`/api/demands/${d.id}/evidence`, data.get('file'), { kind, description: data.get('description') }),
  });
  if (result) { toast('Evidência anexada.'); redraw(result); }
}

function occurrencesSection(d, ctx, aacd, redraw) {
  const list = d.occurrences || [];
  const open = d.status && !['CONCLUIDA', 'CANCELADA'].includes(d.status);
  // Parceiro só recebe "status" quando o trabalho ainda é da sua organização.
  const canAdd = open && (ctx.me.permissions.includes('DEMAND_OCCURRENCE') || !aacd);
  return h('section', { class: 'card section' },
    h('div', { class: 'card-header' }, h('h2', { text: 'Ocorrências' }),
      canAdd ? h('button', { type: 'button', class: 'btn btn-secondary', text: 'Registrar ocorrência', onclick: () => occurrenceDialog(d, redraw) }) : null),
    table({ caption: 'Ocorrências', rows: list, emptyTitle: 'Nenhuma ocorrência registrada', columns: [
      { label: 'Data', render: (o) => formatDateTime(o.at) }, { label: 'Tipo', render: (o) => label(o.type) },
      { label: 'Descrição', render: (o) => o.description }, { label: 'Registrada por', render: (o) => o.byName + (o.fromPartner ? ' (parceiro)' : '') }] }));
}

async function occurrenceDialog(d, redraw) {
  const types = ['ATRASO', 'FALHA_IMPRESSAO', 'FALTA_MATERIAL', 'EQUIPAMENTO', 'LOGISTICA', 'OUTRO'];
  const result = await formDialog({
    title: 'Registrar ocorrência', submitLabel: 'Registrar', intro: 'Ocorrências não mudam a situação da demanda; ficam no histórico.',
    content: [
      field({ label: 'Tipo', name: 'type', type: 'select', required: true, options: types.map((t) => ({ value: t, label: label(t) })) }),
      field({ label: 'Descrição', name: 'description', type: 'textarea', required: true, attrs: { minlength: 5, maxlength: 2000, rows: 3 } }),
    ],
    onSubmit: (data) => post(`/api/demands/${d.id}/occurrences`, { type: data.get('type'), description: data.get('description') }),
  });
  if (result) { toast('Ocorrência registrada.'); redraw(result); }
}

function historySection(d) {
  const history = [...(d.history || [])].reverse();
  return h('section', { class: 'card section', 'aria-labelledby': 'hist-title' },
    h('h2', { id: 'hist-title', text: 'Histórico e rastreabilidade' }),
    history.length ? h('ol', { class: 'timeline', reversed: true }, history.map((e) => h('li', {},
      h('time', { datetime: e.at, text: formatDateTime(e.at) }),
      h('strong', { text: e.label }), e.to ? [' → ', badge(e.to)] : null,
      h('div', { class: 'who', text: `${e.byName} (${(e.byRoles || []).map(label).join(', ')})` }),
      e.justification ? h('p', { text: 'Justificativa: ' + e.justification }) : null,
      details(e.data)))) : empty('Sem histórico'));
}

function details(data) {
  if (!data) return null;
  const entries = Object.entries(data).filter(([, v]) => v !== null && v !== '' && !(Array.isArray(v) && !v.length));
  if (!entries.length) return null;
  const NAMES = { organization: 'Parceiro', printer: 'Impressora', score: 'Pontuação', position: 'Posição', files: 'Arquivos', protocol: 'Protocolo',
    file: 'Arquivo', version: 'Versão', sha256: 'SHA-256', cycle: 'Ciclo', result: 'Resultado', evidenceCount: 'Evidências', nonConforming: 'Não conformes',
    deliveredOn: 'Entregue em', destination: 'Destino', type: 'Tipo', kind: 'Tipo', quantityProduced: 'Quantidade', materialLot: 'Lote', code: 'Código', changes: 'Alterações' };
  const fmt = (v) => Array.isArray(v) ? v.join('; ') : typeof v === 'object' ? Object.entries(v).map(([k, x]) => `${k}: ${x && typeof x === 'object' ? `${JSON.stringify(x.from)} → ${JSON.stringify(x.to)}` : x}`).join('; ') : String(v);
  return h('ul', { class: 'muted' }, entries.map(([k, v]) => h('li', {}, h('span', { text: (NAMES[k] || k) + ': ' }), h('span', { class: k === 'sha256' ? 'mono' : null, text: fmt(v) }))));
}
