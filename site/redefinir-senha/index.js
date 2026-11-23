// Nova senha a partir do link com token (recuperação ou convite).
import { post } from '../comum/api.js';
import { h, mount, onSubmit, alertBox } from '../comum/interface.js';

const reset = document.getElementById('reset-form');
const token = new URLSearchParams(location.hash.slice(1)).get('token');
// Remove o token da barra de endereço e do histórico.
history.replaceState(null, '', location.pathname);

if (!token) {
  mount(reset, alertBox('danger', 'Link incompleto', h('p', {}, 'Abra o link exatamente como recebido ou ', h('a', { href: '/recuperar-senha/', text: 'solicite um novo' }), '.')));
} else {
  onSubmit(reset, async (data) => {
    if (data.get('password') !== data.get('confirm')) {
      throw { message: 'As senhas não conferem.', fields: { confirm: 'Digite a mesma senha nos dois campos.' } };
    }
    await post('/api/auth/password/reset', { token, password: data.get('password') });
    mount(reset, alertBox('success', 'Senha definida', h('p', { text: 'Você já pode entrar com a nova senha.' })),
      h('a', { class: 'btn', href: '/entrar/', text: 'Entrar' }));
  });
}
