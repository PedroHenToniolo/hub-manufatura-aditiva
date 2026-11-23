// Administração: usuários e perfis, instituições, configurações operacionais e auditoria.
import { get, post, put, query } from '../../comum/api.js';
import {
  h, mount, load, loading, table, pagination, badge, label, field, onSubmit, formDialog, toast, formatDateTime,
  checkboxes, checkedValues, intOrNull, numberOrNull, alertBox, plural, NOT_INFORMED,
} from '../../comum/interface.js';

const ROLES = ['ADMIN', 'AACD_STAFF', 'AACD_TECH', 'PARTNER'];
const ENTITY_LABELS = {
  user: 'Usuário', organization: 'Organização', printer: 'Impressora', protocol: 'Protocolo',
  demand: 'Demanda', file: 'Arquivo', settings: 'Configurações',
};

async function showLink(title, link, text) {
  await formDialog({ title, submitLabel: 'Fechar', intro: text, content: [h('p', {}, h('code', { text: link }))], onSubmit: async () => true });
}

export async function users(view, ctx) {
  const q = ctx.query;
  const orgs = (await get('/api/admin/organizations?size=100')).items;
  const userForm = (u = {}) => [
    field({ label: 'Nome', name: 'name', required: true, value: u.name, attrs: { maxlength: 120 } }),
    u.id ? null : field({ label: 'E-mail', name: 'email', type: 'email', required: true }),
    checkboxes('Perfis', 'roles', ROLES.map((r) => ({ value: r, label: label(r) })), u.roles || [],
      'Perfis da AACD e de administração podem ser acumulados. O perfil de parceiro é exclusivo e exige instituição parceira.'),
    field({ label: 'Instituição', name: 'organizationId', type: 'select', value: u.organizationId || '',
      options: [{ value: '', label: 'Nenhuma' }].concat(orgs.map((o) => ({ value: o.id, label: `${o.name} (${o.kind === 'AACD' ? 'AACD' : 'parceiro'})` }))) }),
    h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'orgManager', checked: !!u.orgManager }), 'Gestor da organização parceira')),
    h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'active', checked: u.active !== false }), 'Acesso ativo')),
  ];
  const read = (data, form) => ({
    name: data.get('name'), email: data.get('email') || undefined, roles: checkedValues(form, 'roles'),
    organizationId: data.get('organizationId') || null, orgManager: data.get('orgManager') === 'on', active: data.get('active') === 'on',
  });
  const create = async () => {
    const r = await formDialog({ title: 'Novo usuário', submitLabel: 'Criar e gerar convite', content: userForm(), onSubmit: (data, form) => post('/api/admin/users', read(data, form)) });
    if (!r) return;
    await showLink('Convite gerado', r.inviteLink, `Envie este link a ${r.user.name} por um canal seguro. Ele vale por ${r.expiresInHours} horas, só pode ser usado uma vez e não será exibido de novo.`);
    ctx.refresh();
  };
  const edit = async (u) => {
    const r = await formDialog({ title: 'Editar ' + u.name, submitLabel: 'Salvar', intro: 'Mudanças de perfil ou desativação encerram as sessões abertas do usuário.',
      content: userForm(u), onSubmit: (data, form) => put('/api/admin/users/' + u.id, read(data, form)) });
    if (r) { toast('Usuário atualizado.'); ctx.refresh(); }
  };
  const resetLink = async (u) => {
    const r = await post(`/api/admin/users/${u.id}/reset-link`);
    await showLink('Link de redefinição de senha', r.link, `Envie este link a ${u.name} por um canal seguro. Ele vale por ${r.expiresInMinutes} minutos e só pode ser usado uma vez. O uso fica registrado na auditoria com o seu nome.`);
  };
  const filters = h('form', { class: 'filters card', role: 'search' },
    h('div', { class: 'field grow' }, field({ label: 'Buscar por nome ou e-mail', name: 'q', type: 'search', value: q.get('q') })),
    field({ label: 'Perfil', name: 'role', type: 'select', value: q.get('role') || '', options: [{ value: '', label: 'Todos' }].concat(ROLES.map((r) => ({ value: r, label: label(r) }))) }),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate('/admin/usuarios' + query({ q: data.get('q'), role: data.get('role') })));
  const results = h('div', { 'aria-live': 'polite' });
  const orgName = (id) => (orgs.find((o) => o.id === id) || {}).name || 'Nenhuma';
  const pendingNotice = h('div');
  mount(view, h('div', { class: 'page-header' }, h('h1', { text: 'Usuários e perfis' }), h('button', { type: 'button', class: 'btn', text: '+ Novo usuário', onclick: create })),
    pendingNotice, filters, results);
  get('/api/partners?status=EM_ANALISE&size=1').then((p) => {
    if (p.total > 0) {
      mount(pendingNotice, alertBox('info',
        `${plural(p.total, 'cadastro de parceiro aguarda', 'cadastros de parceiro aguardam')} aprovação`,
        h('p', {}, 'Parceiros que se cadastraram pelo site só recebem trabalhos depois da aprovação. ',
          h('a', { href: '#/parceiros?status=EM_ANALISE', text: 'Revisar cadastros pendentes' }))));
    }
  }).catch(() => {});
  await load(results, () => get('/api/admin/users' + query({ q: q.get('q'), role: q.get('role'), page: q.get('page') })), (r) => [
    table({ caption: 'Usuários', rows: r.items, emptyTitle: 'Nenhum usuário encontrado', columns: [
      { label: 'Nome', render: (u) => u.name },
      { label: 'E-mail', render: (u) => u.email },
      { label: 'Perfis', render: (u) => u.roles.map(label).join(', ') },
      { label: 'Instituição', render: (u) => orgName(u.organizationId) },
      { label: 'Situação', render: (u) => u.active ? badge('OK', 'Ativo') : badge('INATIVA', 'Desativado') },
      { label: 'Último acesso', render: (u) => formatDateTime(u.lastLoginAt, 'Nunca acessou') },
      { label: 'Ações', render: (u) => h('span', { class: 'actions' },
        h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Editar', 'aria-label': 'Editar ' + u.name, onclick: () => edit(u) }),
        h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Link de senha', 'aria-label': 'Gerar link de senha para ' + u.name, onclick: () => resetLink(u) })) }] }),
    pagination(r, (page) => ctx.navigate('/admin/usuarios' + query({ ...Object.fromEntries(q), page }))),
  ]);
}

export async function organizations(view, ctx) {
  const q = ctx.query;
  const catalog = await get('/api/public/catalog');
  const orgFields = (o = {}) => [
    o.id ? null : field({ label: 'Tipo', name: 'kind', type: 'select', required: true, options: [{ value: 'AACD', label: 'Unidade AACD' }, { value: 'PARTNER', label: 'Instituição parceira' }] }),
    o.id ? null : field({ label: 'Tipo de parceiro', name: 'partnerType', type: 'select', hint: 'Só para instituição parceira.',
      options: [{ value: '', label: 'Não se aplica' }].concat(catalog.partnerTypes.map((t) => ({ value: t, label: label(t) }))) }),
    field({ label: 'Nome', name: 'name', required: true, value: o.name, attrs: { maxlength: 160 } }),
    h('div', { class: 'row' }, field({ label: 'Município', name: 'city', required: true, value: o.city, attrs: { maxlength: 80 } }),
      field({ label: 'UF', name: 'state', required: true, value: o.state || 'SP', attrs: { maxlength: 2 } })),
  ];
  const read = (data) => ({ kind: data.get('kind'), partnerType: data.get('partnerType') || null, name: data.get('name'), city: data.get('city'), state: data.get('state') });
  const create = async () => {
    const r = await formDialog({ title: 'Nova instituição', submitLabel: 'Criar', intro: 'Instituições parceiras criadas aqui ficam aguardando a aprovação do credenciamento, como as que se cadastram pelo site.',
      content: orgFields(), onSubmit: (data) => post('/api/admin/organizations', read(data)) });
    if (r) { toast('Instituição criada.'); ctx.refresh(); }
  };
  const edit = async (o) => {
    const r = await formDialog({ title: 'Editar ' + o.name, submitLabel: 'Salvar', content: orgFields(o), onSubmit: (data) => put('/api/admin/organizations/' + o.id, read(data)) });
    if (r) { toast('Instituição atualizada.'); ctx.refresh(); }
  };
  const filters = h('form', { class: 'filters card', role: 'search' },
    h('div', { class: 'field grow' }, field({ label: 'Buscar por nome', name: 'q', type: 'search', value: q.get('q') })),
    field({ label: 'Tipo', name: 'kind', type: 'select', value: q.get('kind') || '', options: [{ value: '', label: 'Todos' }, { value: 'AACD', label: 'AACD' }, { value: 'PARTNER', label: 'Parceiras' }] }),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate('/admin/instituicoes' + query({ q: data.get('q'), kind: data.get('kind') })));
  const results = h('div', { 'aria-live': 'polite' });
  mount(view, h('div', { class: 'page-header' }, h('h1', { text: 'Instituições' }), h('button', { type: 'button', class: 'btn', text: '+ Nova instituição', onclick: create })),
    h('p', {}, 'Para aprovar, rejeitar ou suspender parceiros, use ', h('a', { href: '#/parceiros?status=EM_ANALISE', text: 'Parceiros e credenciamento' }), '.'),
    filters, results);
  await load(results, () => get('/api/admin/organizations' + query({ q: q.get('q'), kind: q.get('kind'), page: q.get('page') })), (r) => [
    table({ caption: 'Instituições', rows: r.items, emptyTitle: 'Nenhuma instituição', columns: [
      { label: 'Nome', render: (o) => o.name },
      { label: 'Tipo', render: (o) => o.kind === 'AACD' ? 'AACD' : `Parceira (${label(o.partnerType)})` },
      { label: 'Município', render: (o) => o.city ? `${o.city}/${o.state || ''}` : NOT_INFORMED },
      { label: 'Credenciamento', render: (o) => o.accreditation ? badge(o.accreditation.status) : 'Não se aplica' },
      { label: 'Ações', render: (o) => h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: 'Editar', 'aria-label': 'Editar ' + o.name, onclick: () => edit(o) }) }] }),
    pagination(r, (page) => ctx.navigate('/admin/instituicoes' + query({ ...Object.fromEntries(q), page }))),
  ]);
}

export async function settings(view) {
  mount(view, loading());
  const s = await get('/api/admin/settings');
  const pre = s.precheck, m = s.matching, w = m.weights, v = pre.minBuildVolume || {};
  const form = h('form', { novalidate: true },
    alertBox('warning', 'Requisitos técnicos', h('p', { text: 'Configure requisitos de credenciamento somente com valores definidos pelos responsáveis da AACD. Requisitos vazios ficam como "não configurado" e exigem análise manual.' })),
    h('section', { class: 'card' }, h('h2', { text: 'Catálogos' }),
      field({ label: 'Tecnologias (separadas por vírgula)', name: 'technologies', required: true, value: s.technologies.join(', ') }),
      field({ label: 'Materiais (separados por vírgula)', name: 'materials', required: true, value: s.materials.join(', ') }),
      field({ label: 'Extensões de arquivo permitidas', name: 'extensions', required: true, value: s.uploads.allowedExtensions.join(', '), hint: 'O tamanho máximo vem da configuração do servidor (variável UPLOAD_MAX_MB).' })),
    h('section', { class: 'card section' }, h('h2', { text: 'Pré-verificação de credenciamento' }),
      checkboxes('Tecnologias aceitas', 'acceptedTechnologies', s.technologies, pre.acceptedTechnologies, 'Sem nenhuma marcada, o requisito fica como não configurado.'),
      checkboxes('Materiais aceitos pela AACD', 'acceptedMaterials', s.materials, pre.acceptedMaterials, 'Sem nenhum marcado, o requisito fica como não configurado.'),
      h('div', { class: 'row' },
        field({ label: 'Mínimo de impressoras ativas', name: 'minPrinters', type: 'number', required: true, value: pre.minPrinters, attrs: { min: 1, max: 50 } }),
        field({ label: 'Volume mínimo X (mm)', name: 'vx', type: 'number', value: v.x, attrs: { min: 1 } }),
        field({ label: 'Y (mm)', name: 'vy', type: 'number', value: v.y, attrs: { min: 1 } }),
        field({ label: 'Z (mm)', name: 'vz', type: 'number', value: v.z, attrs: { min: 1 } }))),
    h('section', { class: 'card section' }, h('h2', { text: 'Recomendação de parceiros (regras)' }),
      h('p', { class: 'hint', text: 'Pesos relativos dos critérios de ordenação, aplicados depois dos filtros obrigatórios.' }),
      h('div', { class: 'row' },
        field({ label: 'Disponibilidade', name: 'w.availability', type: 'number', required: true, value: w.availability, attrs: { min: 0, max: 100 } }),
        field({ label: 'Prazo', name: 'w.deadline', type: 'number', required: true, value: w.deadline, attrs: { min: 0, max: 100 } }),
        field({ label: 'Proximidade', name: 'w.proximity', type: 'number', required: true, value: w.proximity, attrs: { min: 0, max: 100 } }),
        field({ label: 'Carga atual', name: 'w.load', type: 'number', required: true, value: w.load, attrs: { min: 0, max: 100 } })),
      field({ label: 'Ponto de entrega (descrição)', name: 'dp.label', required: true, value: m.deliveryPoint.label, attrs: { maxlength: 120 } }),
      h('div', { class: 'row' },
        field({ label: 'Latitude', name: 'dp.lat', type: 'number', required: true, value: m.deliveryPoint.lat, attrs: { step: 'any' } }),
        field({ label: 'Longitude', name: 'dp.lng', type: 'number', required: true, value: m.deliveryPoint.lng, attrs: { step: 'any' } }),
        field({ label: 'Raio de referência (km)', name: 'radius', type: 'number', required: true, value: m.proximityRadiusKm, attrs: { min: 1, max: 1000 } }))),
    h('p', { class: 'section' }, h('button', { type: 'submit', class: 'btn', text: 'Salvar configurações' })));
  const list = (x) => (x || '').split(',').map((s) => s.trim()).filter(Boolean);
  onSubmit(form, async (data) => {
    const vx = intOrNull(data.get('vx')), vy = intOrNull(data.get('vy')), vz = intOrNull(data.get('vz'));
    await put('/api/admin/settings', {
      technologies: list(data.get('technologies')), materials: list(data.get('materials')),
      precheck: { acceptedTechnologies: checkedValues(form, 'acceptedTechnologies'), acceptedMaterials: checkedValues(form, 'acceptedMaterials'),
        minPrinters: intOrNull(data.get('minPrinters')), ...(vx || vy || vz ? { minBuildVolume: { x: vx, y: vy, z: vz } } : {}) },
      matching: { weights: { availability: intOrNull(data.get('w.availability')), deadline: intOrNull(data.get('w.deadline')),
        proximity: intOrNull(data.get('w.proximity')), load: intOrNull(data.get('w.load')) },
        deliveryPoint: { label: data.get('dp.label'), lat: numberOrNull(data.get('dp.lat')), lng: numberOrNull(data.get('dp.lng')) },
        proximityRadiusKm: intOrNull(data.get('radius')) },
      uploads: { allowedExtensions: list(data.get('extensions')) },
    });
    toast('Configurações salvas. Recalcule a pré-verificação dos parceiros se mudou requisitos.');
  });
  mount(view, h('h1', { text: 'Configurações operacionais' }), form);
}

export async function audit(view, ctx) {
  const q = ctx.query;
  const filters = h('form', { class: 'filters card', role: 'search' },
    field({ label: 'Ação', name: 'action', value: q.get('action'), hint: 'Ex.: LOGIN, DEMAND_ASSIGN' }),
    field({ label: 'Entidade', name: 'entityType', type: 'select', value: q.get('entityType') || '',
      options: [{ value: '', label: 'Todas' }].concat(Object.entries(ENTITY_LABELS).map(([value, text]) => ({ value, label: text }))) }),
    field({ label: 'E-mail do autor', name: 'actor', type: 'email', value: q.get('actor') }),
    field({ label: 'De', name: 'from', type: 'date', value: q.get('from') }),
    field({ label: 'Até', name: 'to', type: 'date', value: q.get('to') }),
    h('button', { class: 'btn', type: 'submit', text: 'Filtrar' }));
  onSubmit(filters, async (data) => ctx.navigate('/admin/auditoria' + query(Object.fromEntries(data))));
  const results = h('div', { 'aria-live': 'polite' });
  mount(view, h('h1', { text: 'Auditoria' }),
    h('p', { class: 'muted', text: 'Ações relevantes registradas sem possibilidade de edição. Senhas, tokens e conteúdo de arquivos nunca são registrados.' }), filters, results);
  const params = Object.fromEntries(['action', 'entityType', 'actor', 'from', 'to', 'page'].map((k) => [k, q.get(k)]));
  params.size = 50;
  await load(results, () => get('/api/admin/audit' + query(params)), (r) => [
    table({ caption: 'Eventos de auditoria', rows: r.items, emptyTitle: 'Nenhum evento encontrado', columns: [
      { label: 'Data', render: (e) => formatDateTime(e.at) },
      { label: 'Ação', render: (e) => h('code', { text: e.action }) },
      { label: 'Autor', render: (e) => e.actorEmail || 'Sistema' },
      { label: 'Entidade', render: (e) => e.entityType ? `${ENTITY_LABELS[e.entityType] || e.entityType} ${e.entityId ? e.entityId.slice(-6) : ''}` : 'Não se aplica' },
      { label: 'Detalhes', render: (e) => Object.entries(e.details || {}).map(([k, v]) => `${k}: ${typeof v === 'object' ? JSON.stringify(v) : v}`).join('; ') || 'Sem detalhes' },
      { label: 'Origem', render: (e) => e.ip || NOT_INFORMED }] }),
    pagination(r, (page) => ctx.navigate('/admin/auditoria' + query({ ...Object.fromEntries(q), page }))),
  ]);
}
