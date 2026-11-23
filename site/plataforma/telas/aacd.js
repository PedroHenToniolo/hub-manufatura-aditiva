// Painel da AACD e relatórios operacionais.
import { get, query } from '../../comum/api.js';
import { h, mount, load, table, badge, formatDay, field, onSubmit, isOverdue } from '../../comum/interface.js';

function stat(value, labelText, href) {
  const cls = value === 0 ? 'stat stat-zero' : 'stat';
  const content = [h('span', { class: 'stat-value', text: String(value) }), h('span', { class: 'stat-label', text: labelText })];
  return href ? h('a', { class: cls, href }, content) : h('div', { class: cls }, content);
}

function demandRows(rows) {
  return table({
    caption: 'Demandas', rows, emptyTitle: 'Nenhuma demanda nesta lista',
    columns: [
      { label: 'Código', render: (d) => h('a', { class: 'nowrap', href: '#/demandas/' + d.id, text: d.code }) },
      { label: 'Título', render: (d) => d.title },
      { label: 'Prioridade', render: (d) => badge(d.priority, d.priorityLabel) },
      { label: 'Situação', render: (d) => badge(d.status, d.statusLabel) },
      { label: 'Prazo', render: (d) => [formatDay(d.dueDate), isOverdue(d.dueDate, d.status) ? h('span', { class: 'badge badge-danger', 'data-symbol': '!', text: 'Atrasada' }) : null] },
    ],
  });
}

const LABELS = {
  RASCUNHO: 'Rascunho', ABERTA: 'Demanda aberta', AGUARDANDO_ACEITE: 'Aguardando aceite', ATRIBUIDA: 'Atribuída',
  EM_PRODUCAO: 'Em produção', AGUARDANDO_INSPECAO: 'Aguardando inspeção', RETRABALHO: 'Retrabalho solicitado',
  REPROVADA: 'Reprovada', APROVADA: 'Aprovada', ENTREGA_REGISTRADA: 'Entrega registrada', CONCLUIDA: 'Concluída', CANCELADA: 'Cancelada',
};

export async function dashboard(view, ctx) {
  const body = h('div');
  const canCreate = ctx.me.permissions.includes('DEMAND_EDIT');
  mount(view, h('div', { class: 'page-header' }, h('h1', { text: 'Painel da AACD' }),
    canCreate ? h('a', { class: 'btn', href: '#/demandas/nova', text: '+ Nova demanda' }) : null), body);
  await load(body, () => get('/api/dashboard'), (d) => [
    h('h2', { text: 'Pendências' }),
    h('div', { class: 'stats' },
      stat(d.pending.openUnassigned, 'Abertas sem atribuição', '#/demandas?status=ABERTA'),
      stat(d.pending.awaitingAcceptance, 'Aguardando aceite do parceiro', '#/demandas?status=AGUARDANDO_ACEITE'),
      stat(d.pending.awaitingInspection, 'Aguardando inspeção', '#/qualidade'),
      stat(d.pending.filesToHomologate, 'Demandas com arquivos a homologar', '#/demandas?pendingFiles=true'),
      stat(d.pending.accreditationsToReview, 'Credenciamentos em análise', '#/parceiros?status=EM_ANALISE'),
      stat(d.pending.readyToComplete, 'Entregues, prontas para concluir', '#/demandas?status=ENTREGA_REGISTRADA'),
      stat(d.overdue, 'Demandas atrasadas', '#/demandas?overdue=true')),
    h('h2', { text: 'Capacidade da rede' }),
    h('div', { class: 'stats' },
      stat(d.capacity.printersAvailable, 'Impressoras livres', '#/rede'),
      stat(d.capacity.printersReserved, 'Impressoras reservadas', '#/rede'),
      stat(d.capacity.printersMaintenance, 'Em manutenção', '#/rede'),
      stat(d.capacity.acceptingPartners + ' de ' + d.capacity.approvedPartners, 'Parceiros credenciados aceitando trabalhos', '#/parceiros?status=APROVADO')),
    h('section', { class: 'card' }, h('h2', { text: 'Urgentes em aberto' }), demandRows(d.urgent)),
    h('section', { class: 'card' }, h('h2', { text: 'Prazos nos próximos 7 dias' }), demandRows(d.dueSoon)),
    h('div', { class: 'grid-2 section' },
      h('section', { class: 'card' }, h('h2', { text: 'Demandas por situação' }),
        table({ caption: 'Demandas por situação', rows: Object.entries(d.byStatus), columns: [
          { label: 'Situação', render: ([code, s]) => badge(code, s.label) },
          { label: 'Quantidade', render: ([code, s]) => h('a', { class: s.count ? null : 'muted', href: '#/demandas?status=' + code, text: String(s.count) }) }] })),
      h('section', { class: 'card' }, h('h2', { text: 'Em aberto por urgência' }),
        table({ caption: 'Demandas em aberto por prioridade', rows: Object.entries(d.byPriority), columns: [
          { label: 'Prioridade', render: ([code, p]) => badge(code, p.label) },
          { label: 'Quantidade', render: ([code, p]) => h('a', { href: '#/demandas?priority=' + code, text: String(p.count) }) }] }))),
  ]);
}

export async function reports(view, ctx) {
  const from = ctx.query.get('from') || '';
  const to = ctx.query.get('to') || '';
  const filter = h('form', { class: 'filters card' },
    field({ label: 'De', name: 'from', type: 'date', value: from }),
    field({ label: 'Até', name: 'to', type: 'date', value: to }),
    h('button', { class: 'btn', type: 'submit', text: 'Aplicar período' }));
  onSubmit(filter, async (data) => ctx.navigate('/relatorios' + query({ from: data.get('from'), to: data.get('to') })));
  const body = h('div');
  mount(view, h('h1', { text: 'Relatórios operacionais' }),
    h('p', { class: 'muted', text: 'Dados agregados, sem referência a pacientes. Período padrão: últimos 6 meses.' }), filter, body);
  await load(body, () => get('/api/reports' + query({ from, to })), (r) => {
    const months = [...new Set(r.createdByMonth.map((m) => m.month).concat(r.completedByMonth.map((m) => m.month)))].sort();
    const count = (list, month) => (list.find((m) => m.month === month) || { count: 0 }).count;
    const inspTotal = r.inspections.APROVADA + r.inspections.RETRABALHO + r.inspections.REPROVADA;
    const pct = (n) => (inspTotal ? Math.round((n / inspTotal) * 100) + '%' : 'Sem inspeções');
    return [
      h('p', { text: `Período: ${formatDay(r.period.from)} a ${formatDay(r.period.to)}` }),
      h('div', { class: 'stats' },
        stat(r.production.completed, 'Demandas concluídas'),
        stat(r.production.onTime, 'Concluídas no prazo'),
        stat(r.production.late, 'Concluídas com atraso'),
        stat(r.production.averageCycleDays, 'Dias médios (abertura → conclusão)'),
        stat(r.production.refusals, 'Recusas de parceiros')),
      h('div', { class: 'grid-2' },
        h('section', { class: 'card' }, h('h2', { text: 'Volume por mês' }),
          table({ caption: 'Demandas criadas e concluídas por mês', rows: months, emptyTitle: 'Sem movimento no período', columns: [
            { label: 'Mês', render: (m) => m.split('-').reverse().join('/') },
            { label: 'Criadas', render: (m) => String(count(r.createdByMonth, m)) },
            { label: 'Concluídas', render: (m) => String(count(r.completedByMonth, m)) }] })),
        h('section', { class: 'card' }, h('h2', { text: 'Resultados de inspeção' }),
          table({ caption: 'Resultados de inspeção', rows: ['APROVADA', 'RETRABALHO', 'REPROVADA'], columns: [
            { label: 'Resultado', render: (k) => badge(k) },
            { label: 'Quantidade', render: (k) => String(r.inspections[k]) },
            { label: 'Percentual', render: (k) => pct(r.inspections[k]) }] }))),
      h('section', { class: 'card section' }, h('h2', { text: 'Inspeções por parceiro' }),
        table({ caption: 'Resultados de inspeção por parceiro', rows: r.byPartner, emptyTitle: 'Nenhuma inspeção no período', columns: [
          { label: 'Parceiro', render: (p) => p.organizationName || 'Organização removida' },
          { label: 'Aprovadas', render: (p) => String(p.approved) },
          { label: 'Retrabalho', render: (p) => String(p.rework) },
          { label: 'Reprovadas', render: (p) => String(p.rejected) }] })),
      h('section', { class: 'card section' }, h('h2', { text: 'Situação atual de todas as demandas' }),
        table({ caption: 'Situação atual', rows: Object.entries(r.currentByStatus), columns: [
          { label: 'Situação', render: ([k]) => badge(k, LABELS[k]) },
          { label: 'Quantidade', render: ([, n]) => String(n) }] })),
    ];
  });
}
