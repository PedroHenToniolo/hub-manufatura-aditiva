// Shell da aplicação autenticada: sessão, menu por perfil e roteamento por hash.
import { get, post } from '../api.js';
import { h, mount, errorState, alertBox, focusTitle } from '../ui.js';
import * as aacd from './views/aacd.js';
import * as demands from './views/demands.js';
import * as demandDetail from './views/demand-detail.js';
import * as network from './views/network.js';
import * as protocols from './views/protocols.js';
import * as partner from './views/partner.js';
import * as admin from './views/admin.js';
import * as account from './views/account.js';

const can = (me, p) => me.permissions.includes(p);
const isPartner = (me) => me.roles.includes('PARTNER');

const ROUTES = [
  { path: '/painel', group: 'Operação AACD', title: 'Painel', view: aacd.dashboard, allow: (me) => can(me, 'DASHBOARD_AACD') },
  { path: '/demandas', group: 'Operação AACD', title: 'Demandas', view: demands.list, allow: (me) => can(me, 'DEMAND_VIEW') },
  { path: '/demandas/nova', view: demands.create, allow: (me) => can(me, 'DEMAND_EDIT') },
  { path: '/demandas/:id', view: demandDetail.render, allow: (me) => can(me, 'DEMAND_VIEW') },
  { path: '/demandas/:id/editar', view: demands.edit, allow: (me) => can(me, 'DEMAND_EDIT') },
  { path: '/producao', group: 'Operação AACD', title: 'Produção e acompanhamento', view: demands.production, allow: (me) => can(me, 'DEMAND_VIEW') },
  { path: '/qualidade', group: 'Operação AACD', title: 'Qualidade e validação', view: demands.quality, allow: (me) => can(me, 'DEMAND_VIEW') },
  { path: '/protocolos', group: 'Operação AACD', title: 'Protocolos e arquivos', view: protocols.list, allow: (me) => can(me, 'PROTOCOL_VIEW') },
  { path: '/protocolos/:id', view: protocols.detail, allow: (me) => can(me, 'PROTOCOL_VIEW') },
  { path: '/parceiros', group: 'Rede de parceiros', title: 'Parceiros e credenciamento', view: network.partners, allow: (me) => can(me, 'NETWORK_VIEW') },
  { path: '/parceiros/:id', view: network.partnerDetail, allow: (me) => can(me, 'NETWORK_VIEW') },
  { path: '/rede', group: 'Rede de parceiros', title: 'Inventário da rede', view: network.inventory, allow: (me) => can(me, 'NETWORK_VIEW') },
  { path: '/relatorios', group: 'Gestão', title: 'Relatórios operacionais', view: aacd.reports, allow: (me) => can(me, 'REPORTS_VIEW') },

  { path: '/parceiro', group: 'Minha organização', title: 'Painel do parceiro', view: partner.dashboard, allow: isPartner },
  { path: '/trabalhos', group: 'Minha organização', title: 'Solicitações e trabalhos', view: partner.jobs, allow: isPartner },
  { path: '/trabalhos/:id', view: demandDetail.render, allow: isPartner },
  { path: '/impressoras', group: 'Minha organização', title: 'Impressoras e materiais', view: partner.printers, allow: isPartner },
  { path: '/disponibilidade', group: 'Minha organização', title: 'Disponibilidade', view: partner.availability, allow: isPartner },
  { path: '/organizacao', group: 'Minha organização', title: 'Organização e equipe', view: partner.organization, allow: isPartner },

  { path: '/admin/usuarios', group: 'Administração', title: 'Usuários e perfis', view: admin.users, allow: (me) => can(me, 'USERS_MANAGE') },
  { path: '/admin/instituicoes', group: 'Administração', title: 'Instituições', view: admin.organizations, allow: (me) => can(me, 'ORGS_MANAGE') },
  { path: '/admin/configuracoes', group: 'Administração', title: 'Configurações', view: admin.settings, allow: (me) => can(me, 'SETTINGS_MANAGE') },
  { path: '/admin/auditoria', group: 'Administração', title: 'Auditoria', view: admin.audit, allow: (me) => can(me, 'AUDIT_VIEW') },

  { path: '/conta', group: 'Conta', title: 'Minha conta', view: account.render, allow: () => true },
];

let me;
const viewEl = document.getElementById('view');
const menuEl = document.getElementById('menu');

function match(path) {
  for (const route of ROUTES) {
    const names = [];
    const pattern = new RegExp('^' + route.path.replace(/:(\w+)/g, (_, n) => { names.push(n); return '([^/]+)'; }) + '$');
    const m = path.match(pattern);
    if (m) return { route, params: Object.fromEntries(names.map((n, i) => [n, decodeURIComponent(m[i + 1])])) };
  }
  return null;
}

function homePath() {
  if (can(me, 'DASHBOARD_AACD')) return '/painel';
  if (isPartner(me)) return '/parceiro';
  // Para o administrador, a tarefa recorrente é aprovar cadastros de parceiros.
  if (can(me, 'ACCREDITATION_DECIDE')) return '/parceiros?status=EM_ANALISE';
  if (can(me, 'USERS_MANAGE')) return '/admin/usuarios';
  return '/conta';
}

export function navigate(path) { location.hash = '#' + path; }

function renderMenu(activePath) {
  const groups = new Map();
  for (const r of ROUTES) {
    if (!r.group || !r.allow(me)) continue;
    if (!groups.has(r.group)) groups.set(r.group, []);
    groups.get(r.group).push(r);
  }
  mount(menuEl, [...groups.entries()].map(([group, routes]) => [
    h('h2', { text: group }),
    h('ul', {}, routes.map((r) => h('li', {}, h('a', {
      href: '#' + r.path, text: r.title,
      'aria-current': activePath === r.path || activePath.startsWith(r.path + '/') ? 'page' : null,
    })))),
  ]));
}

async function route() {
  const raw = location.hash.slice(1) || '';
  const [path, queryString] = raw.split('?');
  if (!path) return navigate(homePath());
  const found = match(path);
  renderMenu(path);
  menuEl.dataset.open = 'false';
  document.querySelector('.menu-toggle').setAttribute('aria-expanded', 'false');
  if (!found) {
    mount(viewEl, h('h1', { text: 'Página não encontrada' }), h('p', {}, h('a', { href: '#' + homePath(), text: 'Voltar ao início' })));
  } else if (!found.route.allow(me)) {
    mount(viewEl, h('h1', { text: 'Acesso negado' }),
      alertBox('warning', null, h('p', { text: 'Seu perfil não tem permissão para esta área. Se precisar dela, fale com o administrador da plataforma.' })));
  } else {
    const ctx = { me, params: found.params, query: new URLSearchParams(queryString || ''), navigate, refresh: route };
    try {
      await found.route.view(viewEl, ctx);
    } catch (err) {
      mount(viewEl, h('h1', { text: found.route.title || 'Erro' }), errorState(err, route));
    }
  }
  const heading = viewEl.querySelector('h1');
  document.title = (heading ? heading.textContent + ' | ' : '') + 'Hub de Manufatura Aditiva';
  focusTitle(viewEl);
}

async function start() {
  try {
    me = await get('/api/auth/me');
  } catch (err) {
    if (err.status === 401) {
      location.replace('/entrar.html?next=' + encodeURIComponent(location.hash || ''));
      return;
    }
    mount(viewEl, errorState(err, start));
    return;
  }
  mount(document.getElementById('user-box'),
    h('span', {}, h('strong', { text: me.name }), me.organization ? ' · ' + me.organization.name : ''),
    h('a', { href: '#/conta', text: 'Minha conta' }),
    h('button', { class: 'btn-link', type: 'button', text: 'Sair', onclick: logout }));
  if (me.demoMode) {
    mount(document.getElementById('demo-banner'), h('p', { class: 'demo-banner', role: 'note',
      text: 'Ambiente de demonstração: todos os dados exibidos são fictícios e marcados com [DEMO].' }));
  }
  const toggle = document.querySelector('.menu-toggle');
  toggle.addEventListener('click', () => {
    const open = menuEl.dataset.open !== 'true';
    menuEl.dataset.open = String(open);
    toggle.setAttribute('aria-expanded', String(open));
  });
  window.addEventListener('hashchange', route);
  route();
}

async function logout() {
  try { await post('/api/auth/logout'); } finally { location.assign('/entrar.html'); }
}

start();
