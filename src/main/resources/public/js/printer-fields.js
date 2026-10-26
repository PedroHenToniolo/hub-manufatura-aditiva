// Campos de impressora, usados no cadastro pÃºblico e na Ã¡rea do parceiro.
import { h, field, checkboxes, checkedValues, intOrNull, numberOrNull, label } from './ui.js';

/** Bloco de campos de uma impressora; prefix diferencia nomes quando hÃ¡ vÃ¡rias no mesmo formulÃ¡rio. */
export function printerFields(catalog, prefix = '', printer = {}) {
  const v = printer.buildVolume || {};
  const statusField = printer.id ? field({ label: 'SituaÃ§Ã£o', name: prefix + 'status', type: 'select', value: printer.status || 'DISPONIVEL',
    options: ['DISPONIVEL', 'MANUTENCAO', 'INATIVA'].map((s) => ({ value: s, label: label(s) })) }) : null;
  return [
    h('div', { class: 'row' },
      field({ label: 'Nome ou identificaÃ§Ã£o', name: prefix + 'name', required: true, value: printer.name, attrs: { maxlength: 80 } }),
      field({ label: 'Modelo', name: prefix + 'model', value: printer.model, attrs: { maxlength: 120 } })),
    h('div', { class: 'row' },
      field({ label: 'Tecnologia', name: prefix + 'technology', type: 'select', required: true, value: printer.technology,
        options: [{ value: '', label: 'Selecione' }].concat(catalog.technologies.map((t) => ({ value: t, label: t }))) }),
      field({ label: 'Bico (mm)', name: prefix + 'nozzleMm', type: 'number', value: printer.nozzleMm, hint: 'Opcional, para FDM.', attrs: { step: '0.05', min: '0.1', max: '3' } }),
      statusField),
    h('fieldset', {},
      h('legend', { text: 'Volume de impressÃ£o (mm) *' }),
      h('div', { class: 'row' },
        field({ label: 'X', name: prefix + 'buildVolume.x', type: 'number', required: true, value: v.x, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Y', name: prefix + 'buildVolume.y', type: 'number', required: true, value: v.y, attrs: { min: 1, max: 5000 } }),
        field({ label: 'Z', name: prefix + 'buildVolume.z', type: 'number', required: true, value: v.z, attrs: { min: 1, max: 5000 } }))),
    checkboxes('Materiais suportados *', prefix + 'materials', catalog.materials, printer.materials || []),
    field({ label: 'ObservaÃ§Ãµes', name: prefix + 'notes', type: 'textarea', value: printer.notes, attrs: { maxlength: 500, rows: 2 } }),
  ];
}

export function readPrinter(form, data, prefix = '') {
  const status = data.get(prefix + 'status');
  return {
    name: data.get(prefix + 'name'),
    model: data.get(prefix + 'model'),
    technology: data.get(prefix + 'technology'),
    nozzleMm: numberOrNull(data.get(prefix + 'nozzleMm')),
    buildVolume: {
      x: intOrNull(data.get(prefix + 'buildVolume.x')),
      y: intOrNull(data.get(prefix + 'buildVolume.y')),
      z: intOrNull(data.get(prefix + 'buildVolume.z')),
    },
    materials: checkedValues(form, prefix + 'materials'),
    notes: data.get(prefix + 'notes'),
    ...(status ? { status } : {}),
  };
}
