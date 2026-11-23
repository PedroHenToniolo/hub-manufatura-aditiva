// Minha conta: dados do usuário e troca de senha.
import { post } from '../../comum/api.js';
import { h, mount, field, onSubmit, toast, label } from '../../comum/interface.js';

export function render(view, ctx) {
  const me = ctx.me;
  const form = h('form', { class: 'card', novalidate: true },
    h('h2', { text: 'Alterar senha' }),
    field({ label: 'Senha atual', name: 'currentPassword', type: 'password', required: true, attrs: { autocomplete: 'current-password' } }),
    field({ label: 'Nova senha', name: 'newPassword', type: 'password', required: true, hint: 'Mínimo de 10 caracteres, com letras e números ou símbolos.', attrs: { minlength: 10, maxlength: 128, autocomplete: 'new-password' } }),
    field({ label: 'Confirme a nova senha', name: 'confirm', type: 'password', required: true, attrs: { autocomplete: 'new-password' } }),
    h('button', { type: 'submit', class: 'btn', text: 'Alterar senha' }));
  onSubmit(form, async (data) => {
    if (data.get('newPassword') !== data.get('confirm')) {
      throw { message: 'As senhas não conferem.', fields: { confirm: 'Digite a mesma senha nos dois campos.' } };
    }
    await post('/api/auth/password/change', { currentPassword: data.get('currentPassword'), newPassword: data.get('newPassword') });
    form.reset();
    toast('Senha alterada.');
  });
  mount(view, h('h1', { text: 'Minha conta' }),
    h('section', { class: 'card' }, h('h2', { text: 'Seus dados' }), h('dl', { class: 'dl' },
      h('dt', { text: 'Nome' }), h('dd', { text: me.name }),
      h('dt', { text: 'E-mail' }), h('dd', { text: me.email }),
      h('dt', { text: 'Perfis' }), h('dd', { text: me.roles.map(label).join(', ') }),
      h('dt', { text: 'Instituição' }), h('dd', { text: me.organization ? me.organization.name : 'Nenhuma' }))),
    h('div', { class: 'section' }, form));
}
