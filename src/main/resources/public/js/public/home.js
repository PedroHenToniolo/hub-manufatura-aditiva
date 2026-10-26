import { get } from '../api.js';
import { h, mount } from '../ui.js';

const target = document.getElementById('overview');

get('/api/public/overview')
  .then((o) => mount(target,
    h('dl', { class: 'dl' },
      h('dt', { text: 'Parceiros credenciados' }), h('dd', { text: String(o.approvedPartners) }),
      h('dt', { text: 'Municípios com parceiros' }), h('dd', { text: o.municipalities.length ? o.municipalities.join(', ') : 'Nenhum ainda' }),
      h('dt', { text: 'Impressoras cadastradas' }), h('dd', { text: String(o.printers) }),
      h('dt', { text: 'Demandas concluídas' }), h('dd', { text: String(o.completedDemands) }))))
  .catch(() => mount(target, h('p', { class: 'muted', text: 'Não foi possível carregar os números da rede agora.' })));
