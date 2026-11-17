// Entrar, recuperar e redefinir senha.
import { get, post } from '../api.js';
import { h, mount, onSubmit, alertBox } from '../interface.js';

const login = document.getElementById('login-form');
const forgot = document.getElementById('forgot-form');
const reset = document.getElementById('reset-form');

if (login) {
  const next = new URLSearchParams(location.search).get('next');
  onSubmit(login, async (data) => {
    await post('/api/auth/login', { email: data.get('email'), password: data.get('password') });
    location.assign('/plataforma.html' + (next && next.startsWith('#/') ? next : ''));
  }, { busyLabel: 'Entrando…' });
  get('/api/public/catalog').then((c) => {
    if (!c.demoMode) return;
    mount(document.getElementById('demo-hint'), alertBox('warning', 'Ambiente de demonstração com dados fictícios',
      h('p', {}, 'Entre com um dos usuários de demonstração, como ', h('code', { text: 'equipe@demo.hub.local' }),
        ', ', h('code', { text: 'tecnico@demo.hub.local' }), ', ', h('code', { text: 'parceiro.maua@demo.hub.local' }),
        ' ou ', h('code', { text: 'admin@demo.hub.local' }), '. A senha é informada pela equipe do projeto.')));
  }).catch(() => {});
}

if (forgot) {
  onSubmit(forgot, async (data) => {
    const r = await post('/api/auth/password/forgot', { email: data.get('email') });
    mount(forgot, alertBox('success', 'Pedido registrado', h('p', { text: r.message })), h('a', { href: '/entrar.html', text: 'Voltar para a tela de entrada' }));
  }, { busyLabel: 'Enviando…' });
}

if (reset) {
  const token = new URLSearchParams(location.hash.slice(1)).get('token');
  // Remove o token da barra de endereço e do histórico.
  history.replaceState(null, '', location.pathname);
  if (!token) {
    mount(reset, alertBox('danger', 'Link incompleto', h('p', {}, 'Abra o link exatamente como recebido ou ', h('a', { href: '/recuperar-senha.html', text: 'solicite um novo' }), '.')));
  } else {
    onSubmit(reset, async (data) => {
      if (data.get('password') !== data.get('confirm')) {
        throw { message: 'As senhas não conferem.', fields: { confirm: 'Digite a mesma senha nos dois campos.' } };
      }
      await post('/api/auth/password/reset', { token, password: data.get('password') });
      mount(reset, alertBox('success', 'Senha definida', h('p', { text: 'Você já pode entrar com a nova senha.' })),
        h('a', { class: 'btn', href: '/entrar.html', text: 'Entrar' }));
    });
  }
}
