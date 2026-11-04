// Componentes de interface compartilhados. Todo conteúdo dinâmico entra como texto (nunca innerHTML).

export function h(tag, attrs = {}, ...children) {
  const el = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs || {})) {
    if (value === null || value === undefined || value === false) continue;
    if (key === 'class') el.className = value;
    else if (key === 'text') el.textContent = value;
    else if (key.startsWith('on') && typeof value === 'function') el.addEventListener(key.slice(2), value);
    else if (key === 'value') el.value = value;
    else if (value === true) el.setAttribute(key, '');
    else el.setAttribute(key, String(value));
  }
  append(el, children);
  return el;
}

function append(el, children) {
  for (const child of children.flat(Infinity)) {
    if (child === null || child === undefined || child === false) continue;
    el.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
}

export function mount(target, ...children) {
  target.replaceChildren();
  append(target, children);
  return target;
}

/** Após redesenhar uma tela, devolve o foco ao título (leitores de tela anunciam a mudança). */
export function focusTitle(container) {
  const title = container.querySelector('h1');
  if (!title) return;
  title.tabIndex = -1;
  title.focus();
}

// ---- Formatação ----------------------------------------------------------------------------

/** Texto padrão para valores ausentes em tabelas e listas de dados. */
export const NOT_INFORMED = 'Não informado';

export function formatDateTime(iso, empty = NOT_INFORMED) {
  if (!iso) return empty;
  return new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

/** Datas de calendário (AAAA-MM-DD) sem conversão de fuso. */
export function formatDay(day, empty = NOT_INFORMED) {
  if (!day) return empty;
  const [y, m, d] = day.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}

export function todayIso() {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
}

/** Sem situação (trabalho já encerrado para o parceiro) nunca é marcado como atrasado. */
export function isOverdue(day, status) {
  return !!status && !!day && day < todayIso() && !['CONCLUIDA', 'CANCELADA', 'ENTREGA_REGISTRADA'].includes(status);
}

/** Volume de impressão {x, y, z} em milímetros. */
export function volumeText(v, empty = NOT_INFORMED) {
  return v ? `X ${v.x} mm, Y ${v.y} mm, Z ${v.z} mm` : empty;
}

// Concordância de número: plural(1, 'registro', 'registros') → "1 registro".
export function plural(count, one, many) {
  return `${count} ${count === 1 ? one : many}`;
}

export function bytes(n) {
  if (n == null) return NOT_INFORMED;
  if (n < 1024) return n + ' B';
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB';
  return (n / 1024 / 1024).toFixed(1) + ' MB';
}

// ---- Selos de situação (texto + símbolo + cor) ------------------------------------------------

const TONES = {
  RASCUNHO: ['neutral', '✎'], ABERTA: ['info', '○'], AGUARDANDO_ACEITE: ['warning', '◷'], ATRIBUIDA: ['primary', '▶'],
  EM_PRODUCAO: ['primary', '⚙'], AGUARDANDO_INSPECAO: ['warning', '◷'], RETRABALHO: ['warning', '↻'], REPROVADA: ['danger', '✕'],
  APROVADA: ['success', '✓'], ENTREGA_REGISTRADA: ['success', '✓'], CONCLUIDA: ['success', '✓'], CANCELADA: ['neutral', '✕'],
  EM_ANALISE: ['warning', '◷'], PENDENCIAS: ['warning', '!'], APROVADO: ['success', '✓'], REJEITADO: ['danger', '✕'], SUSPENSO: ['danger', '‖'],
  URGENTE: ['danger', '!!'], ALTA: ['warning', '!'], MEDIA: ['neutral', '•'], BAIXA: ['neutral', '•'],
  PENDENTE: ['warning', '◷'], HOMOLOGADO: ['success', '✓'], HOMOLOGADA: ['success', '✓'], SUBSTITUIDO: ['neutral', '↺'],
  RETIRADA: ['neutral', '✕'], DEFINIDO: ['success', '✓'],
  DISPONIVEL: ['success', '✓'], MANUTENCAO: ['warning', '⚠'], INATIVA: ['neutral', '✕'],
  OK: ['success', '✓'], AVISO: ['warning', '!'], FALHA: ['danger', '✕'],
  CONFORME: ['success', '✓'], NAO_CONFORME: ['danger', '✕'], NAO_AVALIADO: ['warning', '?'],
};

export const LABELS = {
  ABERTA: 'Demanda aberta', AGUARDANDO_ACEITE: 'Aguardando aceite', ATRIBUIDA: 'Atribuída', EM_PRODUCAO: 'Em produção',
  AGUARDANDO_INSPECAO: 'Aguardando inspeção', ENTREGA_REGISTRADA: 'Entrega registrada', CONCLUIDA: 'Concluída', CANCELADA: 'Cancelada',
  URGENTE: 'Urgente', ALTA: 'Alta', MEDIA: 'Média', BAIXA: 'Baixa',
  EM_ANALISE: 'Em análise', PENDENCIAS: 'Com pendências', APROVADO: 'Aprovado', REJEITADO: 'Rejeitado', SUSPENSO: 'Suspenso',
  PENDENTE: 'Pendente', HOMOLOGADO: 'Homologado', HOMOLOGADA: 'Homologada', SUBSTITUIDO: 'Substituído', RETIRADA: 'Retirada',
  RASCUNHO: 'Rascunho', DEFINIDO: 'Definido', DISPONIVEL: 'Disponível', MANUTENCAO: 'Em manutenção', INATIVA: 'Inativa',
  CONFORME: 'Conforme', NAO_CONFORME: 'Não conforme', NAO_AVALIADO: 'Não avaliado', OK: 'OK', AVISO: 'Aviso', FALHA: 'Falha',
  UNIVERSIDADE: 'Universidade', FABLAB: 'FabLab', EMPRESA: 'Empresa', VOLUNTARIO: 'Voluntário(a)',
  ADMIN: 'Administrador', AACD_STAFF: 'Equipe AACD', AACD_TECH: 'Responsável técnico/clínico', PARTNER: 'Parceiro produtor',
  ATRASO: 'Atraso', FALHA_IMPRESSAO: 'Falha de impressão', FALTA_MATERIAL: 'Falta de material', EQUIPAMENTO: 'Equipamento',
  LOGISTICA: 'Logística', OUTRO: 'Outro', PRODUCAO: 'Produção', INSPECAO: 'Inspeção',
  APROVADA: 'Aprovada', RETRABALHO: 'Retrabalho', REPROVADA: 'Reprovada',
  REFUSE: 'Recusada pelo parceiro', RETURN: 'Devolvida pelo parceiro', WITHDRAW: 'Retirada pela AACD',
  REOPEN: 'Reaberta após reprovação', CANCEL: 'Demanda cancelada',
};

export function label(code) { return LABELS[code] || code || NOT_INFORMED; }

export function badge(code, text) {
  const [tone, symbol] = TONES[code] || ['neutral', '•'];
  return h('span', { class: 'badge badge-' + tone, 'data-symbol': symbol }, text || label(code));
}

// ---- Estados de tela ---------------------------------------------------------------------------

export function loading(text = 'Carregando…') {
  return h('div', { class: 'loading', role: 'status', 'aria-live': 'polite' }, h('span', { class: 'spinner', 'aria-hidden': 'true' }), text);
}

export function empty(title, text, action) {
  return h('div', { class: 'state', role: 'status' }, h('strong', { text: title }), text ? h('p', { text }) : null, action || null);
}

export function alertBox(kind, title, ...body) {
  return h('div', { class: 'alert alert-' + kind, role: kind === 'danger' ? 'alert' : 'status' },
    title ? h('span', { class: 'alert-title', text: title }) : null, ...body);
}

/** Erro de carregamento: acesso negado, sessão expirada ou falha com opção de tentar de novo. */
export function errorState(err, retry) {
  if (err && err.code === 'ACCREDITATION_REQUIRED') {
    return alertBox('info', 'Disponível após a aprovação do credenciamento', h('p', { text: err.message }),
      h('p', {}, h('a', { href: '#/organizacao', text: 'Ver a situação do credenciamento' })));
  }
  if (err && err.status === 403) {
    return alertBox('warning', 'Acesso negado', h('p', { text: 'Seu perfil não tem permissão para ver este conteúdo. Se precisar dele, fale com o administrador da plataforma.' }));
  }
  if (err && err.status === 404) {
    return alertBox('warning', 'Não encontrado', h('p', { text: err.message || 'O item não existe ou não está disponível para você.' }));
  }
  if (err && err.status === 401) {
    return alertBox('warning', 'Sessão expirada', h('p', {}, 'Entre novamente para continuar. ', h('a', { href: '/entrar.html', text: 'Ir para o acesso' })));
  }
  return alertBox('danger', 'Não foi possível carregar', h('p', { text: (err && err.message) || 'O servidor não respondeu como esperado.' }),
    retry ? h('button', { class: 'btn btn-secondary btn-sm', type: 'button', onclick: retry, text: 'Tentar novamente' }) : null);
}

/** Carrega dados num contêiner com estados de carregamento e erro. */
export async function load(container, fetcher, render) {
  mount(container, loading());
  try {
    const data = await fetcher();
    mount(container, render(data));
  } catch (err) {
    mount(container, errorState(err, () => load(container, fetcher, render)));
  }
}

// ---- Avisos --------------------------------------------------------------------------------------

let toastRegion;
export function toast(message, kind = 'info') {
  if (!toastRegion) {
    toastRegion = h('div', { class: 'toast-region', role: 'status', 'aria-live': 'polite' });
    document.body.append(toastRegion);
  }
  const t = h('div', { class: 'toast' + (kind === 'error' ? ' toast-error' : ''), text: message });
  toastRegion.append(t);
  setTimeout(() => t.remove(), 6000);
}

// ---- Tabela responsiva e paginação ---------------------------------------------------------------

export function table({ caption, columns, rows, emptyTitle = 'Nada encontrado', emptyText }) {
  if (!rows || rows.length === 0) return empty(emptyTitle, emptyText);
  return h('div', { class: 'table-wrap' },
    h('table', { class: 'responsive' },
      caption ? h('caption', { class: 'visually-hidden', text: caption }) : null,
      h('thead', {}, h('tr', {}, columns.map((c) => h('th', { scope: 'col', text: c.label })))),
      h('tbody', {}, rows.map((row) => h('tr', {}, columns.map((c) => h('td', { 'data-label': c.label }, c.render(row))))))));
}

export function pagination(result, onPage) {
  if (!result || result.pages <= 1) {
    return h('p', { class: 'pagination muted', text: plural(result ? result.total : 0, 'registro', 'registros') });
  }
  return h('nav', { class: 'pagination', 'aria-label': 'Paginação' },
    h('span', { text: `Página ${result.page} de ${result.pages}, ${plural(result.total, 'registro', 'registros')}` }),
    h('span', { class: 'actions' },
      h('button', { class: 'btn btn-secondary btn-sm', type: 'button', disabled: result.page <= 1, onclick: () => onPage(result.page - 1), text: '← Anterior' }),
      h('button', { class: 'btn btn-secondary btn-sm', type: 'button', disabled: result.page >= result.pages, onclick: () => onPage(result.page + 1), text: 'Próxima →' })));
}

// ---- Formulários -----------------------------------------------------------------------------------

let fieldSeq = 0;

/** Campo rotulado. type: text|email|password|number|date|textarea|select|file. */
export function field({ label: text, name, type = 'text', value, required, hint, options, attrs = {} }) {
  const id = 'f-' + name.replace(/[^\w-]/g, '-') + '-' + (++fieldSeq);
  const hintId = hint ? id + '-hint' : null;
  const common = { id, name, required: !!required, 'aria-describedby': hintId, ...attrs };
  let control;
  if (type === 'textarea') {
    control = h('textarea', common);
    if (value != null) control.value = value;
  } else if (type === 'select') {
    control = h('select', common, options.map((o) => h('option', { value: o.value, selected: String(o.value) === String(value ?? '') }, o.label)));
  } else {
    control = h('input', { type, value: value ?? null, ...common });
  }
  return h('div', { class: 'field' },
    h('label', { for: id }, text, required ? h('span', { 'aria-hidden': 'true', text: ' *' }) : null),
    hint ? h('span', { class: 'hint', id: hintId, text: hint }) : null,
    control);
}

export function checkboxes(legendText, name, options, selected = [], hint) {
  return h('fieldset', {},
    h('legend', { text: legendText }),
    hint ? h('span', { class: 'hint', text: hint }) : null,
    h('div', { class: 'checks' }, options.map((o) => {
      const value = typeof o === 'string' ? o : o.value;
      return h('label', { class: 'check' }, h('input', { type: 'checkbox', name, value, checked: selected.includes(value) }), typeof o === 'string' ? o : o.label);
    })));
}

export function checkedValues(form, name) {
  return [...form.querySelectorAll(`input[name="${name}"]:checked`)].map((i) => i.value);
}

export function clearErrors(form) {
  form.querySelectorAll('.field-error, .form-summary').forEach((e) => e.remove());
  form.querySelectorAll('[aria-invalid]').forEach((e) => {
    e.removeAttribute('aria-invalid');
    const ids = (e.getAttribute('aria-describedby') || '').split(' ').filter((x) => !x.endsWith('-err'));
    if (ids.length) e.setAttribute('aria-describedby', ids.join(' ')); else e.removeAttribute('aria-describedby');
  });
}

/** Mostra erros por campo (nomes do servidor, ex.: "contact.email") e um resumo no topo. */
export function showErrors(form, err) {
  clearErrors(form);
  const fields = (err && err.fields) || {};
  const unmatched = [];
  let first = null;
  for (const [name, message] of Object.entries(fields)) {
    if (name === 'blockers') continue;
    const control = form.querySelector(`[name="${CSS.escape(name)}"]`);
    if (!control) { unmatched.push(message); continue; }
    const errId = control.id + '-err';
    control.setAttribute('aria-invalid', 'true');
    control.setAttribute('aria-describedby', [control.getAttribute('aria-describedby'), errId].filter(Boolean).join(' '));
    const box = control.closest('.field') || control.closest('fieldset') || control.parentElement;
    box.append(h('p', { class: 'field-error', id: errId, text: message }));
    first = first || control;
  }
  const lines = fields.blockers ? fields.blockers.split('\n') : (err && err.message ? [err.message] : []).concat(unmatched);
  const title = fields.blockers ? 'Pré-requisitos não atendidos' : 'Não foi possível concluir';
  const summary = alertBox('danger', title, h('ul', {}, lines.map((l) => h('li', { text: l }))));
  summary.classList.add('form-summary');
  summary.tabIndex = -1;
  form.prepend(summary);
  (first || summary).focus();
}

/** Liga o envio de um formulário a uma ação assíncrona com estado de envio e erros. */
export function onSubmit(form, action, { busyLabel = 'Salvando…' } = {}) {
  form.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    clearErrors(form);
    if (!form.checkValidity()) {
      form.reportValidity();
      return;
    }
    const button = form.querySelector('button[type="submit"]');
    const original = button ? button.textContent : null;
    if (button) { button.disabled = true; button.textContent = busyLabel; }
    try {
      await action(new FormData(form));
    } catch (err) {
      showErrors(form, err);
    } finally {
      if (button && button.isConnected) { button.disabled = false; button.textContent = original; }
    }
  });
  return form;
}

export function intOrNull(v) {
  if (v === null || v === undefined || String(v).trim() === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? Math.trunc(n) : v;
}

export function numberOrNull(v) {
  if (v === null || v === undefined || String(v).trim() === '') return null;
  const n = Number(String(v).replace(',', '.'));
  return Number.isFinite(n) ? n : v;
}

// ---- Diálogos --------------------------------------------------------------------------------------

/**
 * Diálogo modal com formulário. onSubmit(formData, form) pode lançar ApiError, exibido no próprio diálogo.
 * Resolve com o retorno de onSubmit, ou null se cancelado.
 */
export function formDialog({ title, intro, content = [], submitLabel = 'Confirmar', danger = false, onSubmit: action }) {
  return new Promise((resolve) => {
    const titleId = 'dlg-' + (++fieldSeq);
    const form = h('form', { novalidate: false },
      h('div', { class: 'dialog-body' }, h('h2', { id: titleId, text: title }), intro ? h('p', { text: intro }) : null, content),
      h('div', { class: 'dialog-actions' },
        h('button', { type: 'button', class: 'btn btn-secondary', text: 'Cancelar', onclick: () => close(null) }),
        h('button', { type: 'submit', class: 'btn' + (danger ? ' btn-danger' : ''), text: submitLabel })));
    const dlg = h('dialog', { 'aria-labelledby': titleId }, form);
    let settled = false;
    function close(value) {
      if (settled) return;
      settled = true;
      dlg.close();
      dlg.remove();
      resolve(value);
    }
    dlg.addEventListener('cancel', (e) => { e.preventDefault(); close(null); });
    onSubmit(form, async (data) => close(await action(data, form)), { busyLabel: 'Enviando…' });
    document.body.append(dlg);
    dlg.showModal();
    const firstInput = form.querySelector('input, select, textarea');
    if (firstInput) firstInput.focus();
  });
}

export async function confirmDialog(title, message, confirmLabel = 'Confirmar', danger = true) {
  const result = await formDialog({ title, intro: message, submitLabel: confirmLabel, danger, onSubmit: async () => true });
  return result === true;
}

export function fileLink(fileId, name) {
  return h('a', { href: '/api/files/' + encodeURIComponent(fileId), download: name || true, text: name || 'baixar' });
}
