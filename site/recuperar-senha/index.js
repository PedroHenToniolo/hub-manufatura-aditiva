// Pedido de recuperação de senha.
import { post } from '../comum/api.js';
import { h, mount, onSubmit, alertBox } from '../comum/interface.js';

const forgot = document.getElementById('forgot-form');

onSubmit(forgot, async (data) => {
  const r = await post('/api/auth/password/forgot', { email: data.get('email') });
  mount(forgot, alertBox('success', 'Pedido registrado', h('p', { text: r.message })), h('a', { href: '/entrar/', text: 'Voltar para a tela de entrada' }));
}, { busyLabel: 'Enviando…' });
