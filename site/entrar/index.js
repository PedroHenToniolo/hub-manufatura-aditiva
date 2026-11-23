// Tela de entrada: login e aviso dos usuários de demonstração.
import { get, post } from '../comum/api.js';
import { h, mount, onSubmit, alertBox } from '../comum/interface.js';

const login = document.getElementById('login-form');
const next = new URLSearchParams(location.search).get('next');

onSubmit(login, async (data) => {
  await post('/api/auth/login', { email: data.get('email'), password: data.get('password') });
  location.assign('/plataforma/' + (next && next.startsWith('#/') ? next : ''));
}, { busyLabel: 'Entrando…' });

get('/api/public/catalog').then((c) => {
  if (!c.demoMode) return;
  mount(document.getElementById('demo-hint'), alertBox('warning', 'Ambiente de demonstração com dados fictícios',
    h('p', {}, 'Entre com um dos usuários de demonstração, como ', h('code', { text: 'equipe@demo.hub.local' }),
      ', ', h('code', { text: 'tecnico@demo.hub.local' }), ', ', h('code', { text: 'parceiro.maua@demo.hub.local' }),
      ' ou ', h('code', { text: 'admin@demo.hub.local' }), '. A senha é informada pela equipe do projeto.')));
}).catch(() => {});
