// Diálogos das transições da demanda. Cada um coleta exatamente o que o servidor exige.
import { post } from '../../comum/api.js';
import { h, field, formDialog, todayIso, intOrNull, toast, label } from '../../comum/interface.js';

const DANGER = new Set(['CANCEL', 'REJECT', 'REFUSE', 'WITHDRAW', 'RETURN']);

const INTROS = {
  OPEN: 'Ao abrir, a versão do protocolo e os arquivos homologados ficam congelados nesta demanda.',
  ACCEPT: 'Ao aceitar, sua organização assume a produção com os arquivos e parâmetros autorizados.',
  REFUSE: 'A impressora reservada será liberada e a AACD poderá redistribuir a demanda.',
  RETURN: 'Devolver libera a impressora e retorna a demanda para redistribuição.',
  WITHDRAW: 'A atribuição será encerrada e a impressora liberada.',
  START: 'Registra o início da produção.',
  RESTART: 'Inicia um novo ciclo de produção para o retrabalho solicitado.',
  REOPEN: 'A demanda volta a ficar aberta para nova distribuição.',
  COMPLETE: 'Conclui a demanda. Exige inspeção aprovada no ciclo atual e entrega registrada.',
  CANCEL: 'O cancelamento é definitivo e libera qualquer impressora reservada.',
};

function justificationField(required) {
  return field({ label: 'Justificativa', name: 'justification', type: 'textarea', required,
    hint: required ? 'Obrigatória. Fica registrada no histórico com seu nome e a data.' : 'Opcional.', attrs: { minlength: required ? 5 : null, maxlength: 2000, rows: 3 } });
}

/** Abre o diálogo da ação e devolve a demanda atualizada (ou null se cancelado). */
export function runAction(demand, action) {
  const base = '/api/demands/' + demand.id + '/actions/' + action.action;
  const send = async (body) => {
    const updated = await post(base, body);
    toast(`${action.label}: registrado.`);
    return updated;
  };

  if (action.action === 'FINISH_PRODUCTION') return finishDialog(demand, action, send);
  if (['APPROVE', 'REWORK', 'REJECT'].includes(action.action)) return inspectionDialog(demand, action, send);
  if (action.action === 'REGISTER_DELIVERY') return deliveryDialog(action, send);

  return formDialog({
    title: action.label, intro: INTROS[action.action], submitLabel: action.label, danger: DANGER.has(action.action),
    content: [justificationField(action.requiresJustification)],
    onSubmit: (data) => send({ justification: data.get('justification') || null }),
  });
}

function finishDialog(demand, action, send) {
  const cycleEvidence = (demand.evidence || []).filter((e) => e.kind === 'PRODUCAO' && e.cycle === demand.productionCycle).length;
  return formDialog({
    title: action.label,
    intro: `Ciclo de produção ${demand.productionCycle}. Evidências de produção anexadas neste ciclo: ${cycleEvidence}.`,
    submitLabel: 'Enviar para inspeção',
    content: [
      field({ label: 'Quantidade produzida', name: 'quantityProduced', type: 'number', required: true, value: demand.quantity, attrs: { min: 1, max: 500 } }),
      field({ label: 'Lote do material', name: 'materialLot', hint: 'Opcional, ajuda na rastreabilidade.', attrs: { maxlength: 80 } }),
      field({ label: 'Observações da produção', name: 'notes', type: 'textarea', attrs: { maxlength: 2000, rows: 3 } }),
      h('div', { class: 'field' }, h('label', { class: 'check' },
        h('input', { type: 'checkbox', name: 'parametersFollowed', required: true }),
        'Confirmo que usei exatamente os arquivos e parâmetros autorizados neste trabalho *')),
    ],
    onSubmit: (data) => send({
      quantityProduced: intOrNull(data.get('quantityProduced')), materialLot: data.get('materialLot'),
      notes: data.get('notes'), parametersFollowed: data.get('parametersFollowed') === 'on',
    }),
  });
}

function inspectionDialog(demand, action, send) {
  const params = (demand.protocol && demand.protocol.snapshot && demand.protocol.snapshot.parameters) || [];
  const rows = h('div');
  let seq = 0;
  const addRow = (item = '', expected = '', fixed = false) => {
    const i = seq++;
    rows.append(h('fieldset', {},
      h('legend', { text: item || 'Item adicional' }),
      fixed ? h('input', { type: 'hidden', name: `item-${i}`, value: item })
        : field({ label: 'Item verificado', name: `item-${i}`, required: true, value: item, attrs: { maxlength: 160 } }),
      expected ? h('p', { class: 'hint', text: 'Definido no protocolo: ' + expected }) : null,
      h('div', { class: 'row' },
        field({ label: 'Valor observado', name: `observed-${i}`, attrs: { maxlength: 300 } }),
        field({ label: 'Resultado', name: `result-${i}`, type: 'select', required: true, value: 'NAO_AVALIADO',
          options: ['NAO_AVALIADO', 'CONFORME', 'NAO_CONFORME'].map((v) => ({ value: v, label: label(v) })) }))));
  };
  params.forEach((p) => addRow(p.name, [p.value, p.unit].filter(Boolean).join(' '), true));
  addRow('Inspeção visual e dimensional', '', false);
  const evidence = (demand.evidence || []).filter((e) => e.kind === 'INSPECAO' && e.cycle === demand.productionCycle).length;
  const intro = action.action === 'APPROVE'
    ? `Para aprovar, todos os itens precisam estar conformes e é preciso ao menos uma evidência de inspeção (anexadas neste ciclo: ${evidence}).`
    : 'Registre os itens avaliados e a justificativa. O parceiro verá esta avaliação técnica.';
  return formDialog({
    title: `${action.label} (ciclo ${demand.productionCycle})`, intro, submitLabel: action.label, danger: action.action === 'REJECT',
    content: [rows, h('p', {}, h('button', { type: 'button', class: 'btn btn-secondary btn-sm', text: '+ Adicionar item', onclick: () => addRow() })),
      justificationField(true)],
    onSubmit: (data) => {
      const checklist = [];
      for (let i = 0; i < seq; i++) {
        const item = data.get(`item-${i}`);
        if (item) checklist.push({ item, observed: data.get(`observed-${i}`), result: data.get(`result-${i}`) });
      }
      return send({ checklist, justification: data.get('justification') });
    },
  });
}

function deliveryDialog(action, send) {
  return formDialog({
    title: action.label, intro: 'Registre a entrega da peça aprovada ao setor solicitante. Não informe dados do paciente.',
    submitLabel: 'Registrar entrega',
    content: [
      field({ label: 'Data da entrega', name: 'deliveredOn', type: 'date', required: true, value: todayIso(), attrs: { max: todayIso() } }),
      field({ label: 'Setor de destino', name: 'destination', required: true, hint: 'Ex.: oficina ortopédica, setor de reabilitação.', attrs: { maxlength: 160 } }),
      field({ label: 'Observações', name: 'notes', type: 'textarea', attrs: { maxlength: 1000, rows: 2 } }),
    ],
    onSubmit: (data) => send({ deliveredOn: data.get('deliveredOn'), destination: data.get('destination'), notes: data.get('notes') }),
  });
}
