import { get } from '../comum/api.js';
import { h, mount } from '../comum/interface.js';

const target = document.getElementById('overview');
const row = (term, value, kind) => h('div', { class: kind ? 'is-' + kind : null }, h('dt', { text: term }), h('dd', { text: value }));

get('/api/public/overview')
  .then((o) => mount(target,
    h('dl', {},
      row('Parceiros credenciados', String(o.approvedPartners)),
      row('Impressoras cadastradas', String(o.printers)),
      row('Demandas concluídas', String(o.completedDemands)),
      row('Municípios com parceiros', o.municipalities.length ? o.municipalities.join(', ') : 'Nenhum ainda', 'text'))))
  .catch(() => mount(target, h('p', { class: 'muted', text: 'Não foi possível carregar os números da rede agora.' })));
