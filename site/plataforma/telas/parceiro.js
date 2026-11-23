// Área do parceiro produtor: painel, trabalhos, impressoras, disponibilidade, organização e equipe.
import { get, post, put, del, upload, query } from '../../comum/api.js';
import {
  h, mount, load, loading, table, pagination, badge, label, field, onSubmit, formDialog, confirmDialog, toast,
  formatDay, formatDateTime, fileLink, alertBox, intOrNull, numberOrNull, isOverdue,
} from '../../comum/interface.js';
import { printerFields, readPrinter } from '../../comum/campos-impressora.js';
import { printerTable } from './rede.js';

function accreditationNotice(acc) {
  const last = acc.lastDecision || (acc.decisions || []).slice(-1)[0];
  const messages = {
    EM_ANALISE: ['info', 'Cadastro aguardando aprovação', 'A AACD vai analisar os dados enviados. Enquanto isso, mantenha impressoras, disponibilidade e documentos atualizados. Trabalhos e convites para a equipe são liberados depois da aprovação.'],
    PENDENCIAS: ['warning', 'Credenciamento com pendências', 'Corrija os itens indicados abaixo e use "Reenviar para análise" em Organização e equipe.'],
    APROVADO: ['success', 'Credenciamento aprovado', 'Sua organização pode receber solicitações de produção e convidar integrantes para a equipe.'],
    REJEITADO: ['danger', 'Credenciamento não aprovado', 'Veja a justificativa abaixo. Para pedir uma nova análise, fale com a AACD.'],
    SUSPENSO: ['danger', 'Credenciamento suspenso', 'Você pode concluir ou devolver os trabalhos já aceitos, mas não recebe novos enquanto durar a suspensão.'],
  };
  const [kind, title, text] = messages[acc.status] || ['info', acc.status, ''];
  return alertBox(kind, title, h('p', { text }),
    last && last.justification ? h('p', {}, h('strong', { text: `${last.label} (${formatDateTime(last.at)}): ` }), last.justification) : null);
}

export async function dashboard(view) {
  const body = h('div');
  mount(view, h('h1', { text: 'Painel do parceiro' }), body);
  await load(body, () => get('/api/my/dashboard'), (d) => [
    h('p', { class: 'muted', text: d.organization.name }),
    accreditationNotice(d.accreditation),
    !['APROVADO', 'SUSPENSO'].includes(d.accreditation.status) ? null : h('div', { class: 'stats' },
      stat(d.jobs.requests, 'Solicitações aguardando sua resposta', '#/trabalhos?view=solicitacoes'),
      stat(d.jobs.assigned, 'Aceitos, a iniciar', '#/trabalhos?view=ativos'),
      stat(d.jobs.inProduction, 'Em produção', '#/trabalhos?view=ativos'),
      stat(d.jobs.rework, 'Retrabalho solicitado', '#/trabalhos?view=ativos'),
      stat(d.jobs.awaitingInspection, 'Aguardando inspeção da AACD', '#/trabalhos?view=ativos'),
      stat(d.jobs.completed, 'Aprovados/entregues', '#/trabalhos?view=historico')),
    h('div', { class: 'stats' },
      stat(d.printers.total, 'Impressoras cadastradas', '#/impressoras'),
      stat(d.printers.reserved, 'Reservadas para trabalhos', '#/impressoras'),
      stat(d.organization.availability && d.organization.availability.accepting ? 'Sim' : 'Não', 'Aceitando novos trabalhos', '#/disponibilidade')),
    d.accreditation.precheck ? h('section', { class: 'card' }, h('h2', { text: 'Pré-verificação automática' }),
      h('p', { class: 'muted', text: d.accreditation.precheck.disclaimer }),
      h('ul', { class: 'checklist' }, d.accreditation.precheck.items.map((i) => h('li', {}, badge(i.level), ' ', h('strong', { text: i.rule + ': ' }), i.message)))) : null,
  ]);
}

function stat(value, text, href) {
  return h('a', { class: value === 0 ? 'stat stat-zero' : 'stat', href }, h('span', { class: 'stat-value', text: String(value) }), h('span', { class: 'stat-label', text }));
}

const VIEWS = [['solicitacoes', 'Solicitações recebidas'], ['ativos', 'Em andamento'], ['historico', 'Histórico e avaliações']];

export async function jobs(view, ctx) {
  const current = ctx.query.get('view') || 'solicitacoes';
  const tabs = h('nav', { class: 'actions section', 'aria-label': 'Visões de trabalhos' }, VIEWS.map(([key, text]) =>
    h('a', { class: 'btn ' + (key === current ? '' : 'btn-secondary'), href: '#/trabalhos?view=' + key, 'aria-current': key === current ? 'page' : null, text })));
  const results = h('div', { 'aria-live': 'polite' });
  mount(view, h('h1', { text: 'Solicitações e trabalhos' }),
    h('p', { class: 'muted', text: 'Você vê apenas as informações técnicas necessárias para produzir. Abra um trabalho para aceitar, recusar, registrar o andamento ou ocorrências.' }),
    tabs, results);
  await load(results, () => get('/api/my/jobs' + query({ view: current, page: ctx.query.get('page') })), (r) => [
    table({ caption: VIEWS.find(([k]) => k === current)[1], rows: r.items,
      emptyTitle: current === 'solicitacoes' ? 'Nenhuma solicitação aguardando resposta' : 'Nenhum trabalho nesta lista', columns: [
        { label: 'Código', render: (d) => h('a', { class: 'nowrap', href: '#/trabalhos/' + d.id, text: d.code }) },
        { label: 'Título', render: (d) => d.title },
        { label: 'Prioridade', render: (d) => badge(d.priority, d.priorityLabel) },
        { label: 'Situação', render: (d) => badge(d.status || 'CANCELADA', d.statusLabel) },
        { label: 'Prazo', render: (d) => [formatDay(d.dueDate), isOverdue(d.dueDate, d.status) ? h('span', { class: 'badge badge-danger', 'data-symbol': '!', text: ' Atrasada' }) : null] },
        { label: 'Impressora', render: (d) => (d.assignment && d.assignment.printerName) || 'Não definida' },
        { label: 'Atribuído em', render: (d) => d.assignment ? formatDateTime(d.assignment.assignedAt) : 'Não atribuído' }] }),
    pagination(r, (page) => ctx.navigate('/trabalhos' + query({ view: current, page }))),
  ]);
}

export async function printers(view, ctx) {
  const catalog = await get('/api/public/catalog');
  const body = h('div');
  const edit = async (printer) => {
    const saved = await formDialog({
      title: printer ? `Editar ${printer.name}` : 'Nova impressora', submitLabel: 'Salvar',
      intro: 'Alterações nos equipamentos recalculam a pré-verificação automática.',
      content: printerFields(catalog, '', printer || {}),
      onSubmit: (data, form) => {
        const p = readPrinter(form, data);
        return printer ? put('/api/my/printers/' + printer.id, p) : post('/api/my/printers', p);
      },
    });
    if (saved) { toast('Impressora salva.'); ctx.refresh(); }
  };
  const remove = async (printer) => {
    if (!(await confirmDialog('Remover impressora', `Remover "${printer.name}" do cadastro? Esta ação não pode ser desfeita.`, 'Remover'))) return;
    try {
      await del('/api/my/printers/' + printer.id);
      toast('Impressora removida.');
      ctx.refresh();
    } catch (err) {
      toast(err.message, 'error');
    }
  };
  mount(view, h('div', { class: 'page-header' }, h('h1', { text: 'Impressoras e materiais' }),
    h('button', { type: 'button', class: 'btn', text: '+ Nova impressora', onclick: () => edit(null) })),
  h('p', { class: 'muted', text: 'A recomendação de trabalhos usa estes dados. Mantenha tecnologia, volume, materiais e situação de cada impressora em dia.' }), body);
  await load(body, () => get('/api/my/printers'), (list) => printerTable(list, (p) => h('span', { class: 'actions' },
    h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Editar', 'aria-label': 'Editar ' + p.name, onclick: () => edit(p) }),
    h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Remover', 'aria-label': 'Remover ' + p.name, disabled: !!p.reservedFor, onclick: () => remove(p) }))));
}

export async function availability(view) {
  mount(view, loading());
  const org = await get('/api/my/organization');
  const a = org.availability || {};
  const form = h('form', { class: 'card', novalidate: true },
    h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'accepting', checked: a.accepting !== false }),
      'Aceitando novos trabalhos'), h('span', { class: 'hint', text: 'Desmarque para pausar o recebimento de solicitações (ex.: férias, manutenção).' })),
    h('div', { class: 'row' },
      field({ label: 'Horas disponíveis por semana', name: 'weeklyHours', type: 'number', required: true, value: a.weeklyHours, attrs: { min: 0, max: 168 } }),
      field({ label: 'Prazo típico de produção (dias)', name: 'leadTimeDays', type: 'number', required: true, value: a.leadTimeDays, attrs: { min: 1, max: 365 } })),
    field({ label: 'Observações', name: 'notes', type: 'textarea', value: a.notes, attrs: { maxlength: 500, rows: 3 } }),
    h('button', { type: 'submit', class: 'btn', text: 'Salvar disponibilidade' }));
  onSubmit(form, async (data) => {
    await put('/api/my/availability', { accepting: data.get('accepting') === 'on', weeklyHours: intOrNull(data.get('weeklyHours')),
      leadTimeDays: intOrNull(data.get('leadTimeDays')), notes: data.get('notes') });
    toast('Disponibilidade atualizada.');
  });
  mount(view, h('h1', { text: 'Disponibilidade e capacidade' }),
    h('p', { class: 'muted', text: a.updatedAt ? 'Última atualização: ' + formatDateTime(a.updatedAt) : '' }), form);
}

export async function organization(view, ctx) {
  mount(view, loading());
  const [org, catalog] = await Promise.all([get('/api/my/organization'), get('/api/public/catalog')]);
  const acc = org.accreditation;
  const loc = org.location && org.location.source === 'INFORMADA' ? org.location : {};
  const profile = h('form', { class: 'card', novalidate: true },
    h('h2', { text: 'Perfil da organização' }),
    field({ label: 'Nome', name: 'name', required: true, value: org.name, attrs: { maxlength: 160 } }),
    field({ label: 'Tipo de parceiro', name: 'partnerType', type: 'select', required: true, value: org.partnerType,
      options: catalog.partnerTypes.map((t) => ({ value: t, label: label(t) })) }),
    field({ label: 'Descrição', name: 'description', type: 'textarea', value: org.description, attrs: { maxlength: 1000, rows: 3 } }),
    h('div', { class: 'row' },
      field({ label: 'Município', name: 'city', required: true, value: org.city, attrs: { maxlength: 80, list: 'municipios' } }),
      field({ label: 'UF', name: 'state', required: true, value: org.state, attrs: { maxlength: 2 } }),
      field({ label: 'Latitude', name: 'lat', type: 'number', value: loc.lat, attrs: { step: 'any' } }),
      field({ label: 'Longitude', name: 'lng', type: 'number', value: loc.lng, attrs: { step: 'any' } })),
    h('datalist', { id: 'municipios' }, catalog.municipalities.map((m) => h('option', { value: m }))),
    h('fieldset', {}, h('legend', { text: 'Responsável' }),
      field({ label: 'Nome', name: 'contact.name', required: true, value: org.contact && org.contact.name, attrs: { maxlength: 120 } }),
      field({ label: 'E-mail', name: 'contact.email', type: 'email', required: true, value: org.contact && org.contact.email }),
      field({ label: 'Telefone', name: 'contact.phone', value: org.contact && org.contact.phone, attrs: { maxlength: 30 } })),
    h('button', { type: 'submit', class: 'btn', text: 'Salvar perfil' }));
  onSubmit(profile, async (data) => {
    await put('/api/my/organization', {
      name: data.get('name'), partnerType: data.get('partnerType'), description: data.get('description'),
      city: data.get('city'), state: (data.get('state') || '').toUpperCase(), lat: numberOrNull(data.get('lat')), lng: numberOrNull(data.get('lng')),
      contact: { name: data.get('contact.name'), email: data.get('contact.email'), phone: data.get('contact.phone') },
    });
    toast('Perfil atualizado.');
    ctx.refresh();
  });

  const resubmit = acc.status === 'PENDENCIAS' ? h('button', { type: 'button', class: 'btn', text: 'Reenviar para análise', onclick: async () => {
    const r = await formDialog({ title: 'Reenviar para análise', submitLabel: 'Reenviar', intro: 'Informe o que foi corrigido.',
      content: [field({ label: 'Nota para a AACD', name: 'note', type: 'textarea', attrs: { maxlength: 1000, rows: 3 } })],
      onSubmit: (data) => post('/api/my/accreditation/resubmit', { note: data.get('note') }) });
    if (r) { toast('Cadastro reenviado para análise.'); ctx.refresh(); }
  } }) : null;

  const teamBox = h('div');
  const documentsBox = h('div');
  mount(view, h('h1', { text: 'Organização e equipe' }),
    h('section', { class: 'section' }, h('h2', { text: 'Credenciamento' }), accreditationNotice(acc), resubmit,
      h('details', { class: 'section' }, h('summary', { text: 'Histórico de decisões' }),
        table({ caption: 'Decisões', rows: [...(acc.decisions || [])].reverse(), emptyTitle: 'Nenhuma decisão ainda', columns: [
          { label: 'Data', render: (d) => formatDateTime(d.at) }, { label: 'Decisão', render: (d) => d.label },
          { label: 'Situação', render: (d) => badge(d.to) }, { label: 'Por', render: (d) => d.byName }, { label: 'Justificativa', render: (d) => d.justification || 'Sem justificativa' }] }))),
    profile,
    h('section', { class: 'card section' }, h('h2', { text: 'Documentos de credenciamento' }), documentsBox),
    h('section', { class: 'card section' }, h('h2', { text: 'Equipe' }), teamBox));
  drawDocuments(documentsBox, org, ctx);
  await load(teamBox, () => get('/api/my/team'), (team) => drawTeam(team, ctx, acc.status));
}

function drawDocuments(box, org, ctx) {
  mount(box,
    h('p', { class: 'muted', text: 'Fichas técnicas, certificados de materiais e outros documentos solicitados pela AACD (PDF ou imagem).' }),
    table({ caption: 'Documentos', rows: org.documents || [], emptyTitle: 'Nenhum documento enviado', columns: [
      { label: 'Arquivo', render: (d) => fileLink(d.fileId, d.name) }, { label: 'Descrição', render: (d) => d.description || 'Sem descrição' },
      { label: 'Enviado em', render: (d) => formatDateTime(d.uploadedAt) }] }),
    h('button', { type: 'button', class: 'btn btn-secondary', text: 'Enviar documento', onclick: async () => {
      const r = await formDialog({ title: 'Enviar documento', submitLabel: 'Enviar',
        content: [field({ label: 'Arquivo (PDF, PNG, JPG ou TXT)', name: 'file', type: 'file', required: true, attrs: { accept: '.pdf,.png,.jpg,.jpeg,.txt' } }),
          field({ label: 'Descrição', name: 'description', attrs: { maxlength: 300 } })],
        onSubmit: (data) => upload('/api/my/documents', data.get('file'), { description: data.get('description') }) });
      if (r) { toast('Documento enviado.'); ctx.refresh(); }
    } }));
}

function drawTeam(team, ctx, accreditationStatus) {
  const manager = ctx.me.orgManager;
  const canInvite = manager && accreditationStatus === 'APROVADO';
  const invite = async () => {
    const r = await formDialog({ title: 'Convidar integrante', submitLabel: 'Gerar convite',
      intro: 'O integrante terá acesso aos trabalhos e equipamentos da organização.',
      content: [field({ label: 'Nome', name: 'name', required: true, attrs: { maxlength: 120 } }), field({ label: 'E-mail', name: 'email', type: 'email', required: true })],
      onSubmit: (data) => post('/api/my/team', { name: data.get('name'), email: data.get('email') }) });
    if (!r) return;
    await formDialog({ title: 'Convite gerado', submitLabel: 'Fechar',
      intro: `Envie este link a ${r.user.name} por um canal seguro. Ele vale por ${r.expiresInHours} horas e só pode ser usado uma vez. Ele não será exibido novamente.`,
      content: [h('p', {}, h('code', { text: r.inviteLink }))], onSubmit: async () => true });
    ctx.refresh();
  };
  const deactivate = async (u) => {
    if (!(await confirmDialog('Desativar integrante', `Desativar o acesso de ${u.name}? Ele perderá o acesso imediatamente.`, 'Desativar'))) return;
    await del('/api/my/team/' + u.id);
    toast('Acesso desativado.');
    ctx.refresh();
  };
  return [
    table({ caption: 'Equipe', rows: team, columns: [
      { label: 'Nome', render: (u) => u.name + (u.orgManager ? ' (gestor)' : '') },
      { label: 'E-mail', render: (u) => u.email },
      { label: 'Situação', render: (u) => !u.active ? badge('INATIVA', 'Inativo') : u.invitePending ? badge('PENDENTE', 'Convite pendente') : badge('OK', 'Ativo') },
      manager ? { label: 'Ações', render: (u) => u.active && u.id !== ctx.me.id ? h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Desativar', 'aria-label': 'Desativar ' + u.name, onclick: () => deactivate(u) }) : 'Nenhuma' } : null,
    ].filter(Boolean) }),
    canInvite ? h('p', { class: 'section' }, h('button', { type: 'button', class: 'btn btn-secondary', text: 'Convidar integrante', onclick: invite }))
      : h('p', { class: 'muted', text: manager
        ? 'Convites para a equipe ficam disponíveis depois que o credenciamento da organização for aprovado.'
        : 'Somente o gestor da organização pode convidar ou desativar integrantes.' }),
  ];
}
