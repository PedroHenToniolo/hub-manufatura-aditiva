import { get, post } from '../comum/api.js';
import { h, mount, field, onSubmit, intOrNull, numberOrNull, alertBox, badge, errorState, label } from '../comum/interface.js';
import { printerFields, readPrinter } from '../comum/campos-impressora.js';

const root = document.getElementById('cadastro');

get('/api/public/catalog').then(render).catch((err) => mount(root, errorState(err, () => location.reload())));

function render(catalog) {
  const printersBox = h('div', { id: 'impressoras' });
  const addButton = h('button', { type: 'button', class: 'btn btn-secondary', text: '+ Adicionar outra impressora', onclick: () => addPrinter() });

  function addPrinter() {
    const index = printersBox.children.length;
    const remove = h('button', { type: 'button', class: 'btn-link', text: 'Remover esta impressora' });
    const block = h('fieldset', { class: 'printer-block' },
      h('legend', { text: `Impressora ${index + 1}` }), printerFields(catalog, `printers[${index}].`), remove);
    remove.addEventListener('click', () => {
      if (printersBox.children.length === 1) return;
      block.remove();
      renumber();
      printersBox.querySelector('input')?.focus();
    });
    printersBox.append(block);
    renumber();
  }

  // Mantém os nomes alinhados aos índices enviados, para os erros do servidor caírem no campo certo.
  function renumber() {
    [...printersBox.children].forEach((block, i) => {
      block.querySelector('legend').textContent = `Impressora ${i + 1}`;
      block.querySelectorAll('[name]').forEach((el) => { el.name = el.name.replace(/^printers\[\d+\]\./, `printers[${i}].`); });
      block.querySelector('.btn-link').hidden = printersBox.children.length === 1;
    });
  }

  const municipalities = h('datalist', { id: 'municipios' }, catalog.municipalities.map((m) => h('option', { value: m })));
  const form = h('form', { novalidate: true },
    h('fieldset', {},
      h('legend', { text: 'Organização' }),
      field({ label: 'Nome da instituição ou do(a) voluntário(a)', name: 'organization.name', required: true, attrs: { maxlength: 160, autocomplete: 'organization' } }),
      field({ label: 'Tipo de parceiro', name: 'organization.partnerType', type: 'select', required: true,
        options: [{ value: '', label: 'Selecione' }].concat(catalog.partnerTypes.map((t) => ({ value: t, label: label(t) }))) }),
      field({ label: 'Descrição', name: 'organization.description', type: 'textarea', hint: 'Laboratório, curso ou área de atuação (opcional).', attrs: { maxlength: 1000, rows: 3 } }),
      h('div', { class: 'row' },
        field({ label: 'Município', name: 'organization.city', required: true, hint: 'Escolha da lista ou digite.', attrs: { list: 'municipios', maxlength: 80 } }),
        field({ label: 'UF', name: 'organization.state', required: true, value: 'SP', attrs: { maxlength: 2, minlength: 2 } })),
      municipalities,
      h('details', {},
        h('summary', { text: 'Informar coordenadas exatas (opcional)' }),
        h('p', { class: 'hint', text: 'Sem coordenadas, a proximidade é estimada pelo centro do município, quando ele está na lista.' }),
        h('div', { class: 'row' },
          field({ label: 'Latitude', name: 'organization.lat', type: 'number', attrs: { step: 'any', min: -90, max: 90 } }),
          field({ label: 'Longitude', name: 'organization.lng', type: 'number', attrs: { step: 'any', min: -180, max: 180 } })))),
    h('fieldset', {},
      h('legend', { text: 'Responsável' }),
      field({ label: 'Nome completo', name: 'contact.name', required: true, attrs: { maxlength: 120, autocomplete: 'name' } }),
      field({ label: 'E-mail', name: 'contact.email', type: 'email', required: true, hint: 'Você vai usar este e-mail para entrar na plataforma.', attrs: { autocomplete: 'email' } }),
      field({ label: 'Telefone', name: 'contact.phone', type: 'text', hint: 'Opcional.', attrs: { maxlength: 30, autocomplete: 'tel' } })),
    h('fieldset', {},
      h('legend', { text: 'Acesso' }),
      field({ label: 'Senha', name: 'password', type: 'password', required: true, hint: 'Mínimo de 10 caracteres, com letras e números ou símbolos.', attrs: { minlength: 10, maxlength: 128, autocomplete: 'new-password' } }),
      field({ label: 'Confirme a senha', name: 'passwordConfirm', type: 'password', required: true, attrs: { autocomplete: 'new-password' } })),
    h('fieldset', {},
      h('legend', { text: 'Capacidade produtiva inicial' }),
      h('div', { class: 'row' },
        field({ label: 'Horas disponíveis por semana', name: 'availability.weeklyHours', type: 'number', required: true, attrs: { min: 0, max: 168 } }),
        field({ label: 'Prazo típico de produção (dias)', name: 'availability.leadTimeDays', type: 'number', required: true, attrs: { min: 1, max: 365 } })),
      field({ label: 'Observações sobre disponibilidade', name: 'availability.notes', type: 'textarea', attrs: { maxlength: 500, rows: 2 } })),
    h('h2', { text: 'Impressoras' }),
    printersBox,
    h('p', {}, addButton),
    h('fieldset', {},
      h('legend', { text: 'Uso dos dados' }),
      h('p', { class: 'hint', text: 'Os dados informados são usados apenas no credenciamento e na operação do Elo3D e ficam visíveis para a equipe da AACD. Eles não são compartilhados com terceiros.' }),
      h('div', { class: 'field' }, h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'consent', required: true }),
        'Concordo com o uso dos dados para o credenciamento *'))),
    h('button', { type: 'submit', class: 'btn', text: 'Enviar cadastro' }));
  addPrinter();

  onSubmit(form, async (data) => {
    if (data.get('password') !== data.get('passwordConfirm')) {
      throw { message: 'As senhas não conferem.', fields: { passwordConfirm: 'Digite a mesma senha nos dois campos.' } };
    }
    const printers = [...printersBox.children].map((_, i) => readPrinter(form, data, `printers[${i}].`));
    const result = await post('/api/public/partners', {
      organization: {
        name: data.get('organization.name'), partnerType: data.get('organization.partnerType'),
        description: data.get('organization.description'), city: data.get('organization.city'),
        state: (data.get('organization.state') || '').toUpperCase(),
        lat: numberOrNull(data.get('organization.lat')), lng: numberOrNull(data.get('organization.lng')),
      },
      contact: { name: data.get('contact.name'), email: data.get('contact.email'), phone: data.get('contact.phone') },
      password: data.get('password'),
      availability: {
        weeklyHours: intOrNull(data.get('availability.weeklyHours')),
        leadTimeDays: intOrNull(data.get('availability.leadTimeDays')),
        notes: data.get('availability.notes'),
      },
      printers,
      consent: data.get('consent') === 'on',
    });
    showResult(result.precheck);
  }, { busyLabel: 'Enviando…' });

  mount(root, form);

  function showResult(precheck) {
    const heading = h('h2', { tabindex: '-1', text: 'Cadastro recebido' });
    mount(root,
      alertBox('success', null, heading, h('p', { text: 'Seu cadastro aguarda a aprovação da AACD. Você já pode entrar para acompanhar a análise e atualizar impressoras, disponibilidade e documentos. Solicitações de trabalho e convites para a equipe são liberados depois da aprovação.' })),
      h('section', { class: 'card' },
        h('h2', { text: 'Resultado da pré-verificação automática' }),
        h('p', { class: 'muted', text: precheck.disclaimer }),
        h('ul', { class: 'checklist' }, precheck.items.map((i) => h('li', {}, badge(i.level), ' ', h('strong', { text: i.rule + ': ' }), i.message)))),
      h('p', {}, h('a', { class: 'btn', href: '/entrar/', text: 'Entrar na plataforma' })));
    heading.focus();
  }
}
