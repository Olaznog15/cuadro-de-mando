import { avisar, elegir, formulario, FRECUENCIAS, pedir, principal, t } from './comun.js';
import { boton, campo, el, lista } from './dom.js';

export async function verMedir() {
  const { kpis, departamentos, empleados } = await pedir('opciones');
  if (!kpis.length) {
    principal.replaceChildren(el('p', {}, t('sin_vision')));
    return;
  }
  const quien = el('div');
  /** Solo se ofrecen los departamentos y empleados asignados al KPI elegido. */
  const ofrecer = id => {
    const kpi = kpis.find(k => String(k.id) === id);
    const suyos = (todos, ids) => elegir(todos.filter(o => ids.includes(o.id)));
    const opciones = [
      ['', t('toda')],
      ...suyos(departamentos, kpi.departamentos).map(([v, n]) => ['departamento:' + v, n]),
      ...suyos(empleados, kpi.empleados).map(([v, n]) => ['empleado:' + v, n]),
    ];
    quien.replaceChildren(lista(t('medicion_de'), 'de', opciones));
  };
  const kpi = lista(t('kpi'), 'kpi', elegir(kpis));
  kpi.addEventListener('change', evento => ofrecer(evento.target.value));
  ofrecer(String(kpis[0].id));
  principal.replaceChildren(el('h1', {}, t('medir')), formulario({ class: 'columna' }, async ({ de, ...datos }) => {
    const [tipo, id] = de.split(':');
    await pedir('mediciones', id ? { ...datos, [tipo]: id } : datos);
    avisar(t('guardado'));
  },
  kpi, quien,
  lista(t('frecuencia'), 'frecuencia', FRECUENCIAS, 'ANUAL'),
  campo(t('fecha'), { name: 'fecha', type: 'date', value: `${new Date().getFullYear()}-01-01` }),
  campo(t('valor_objetivo'), { name: 'objetivo', inputmode: 'decimal' }),
  campo(t('real'), { name: 'real', inputmode: 'decimal' }),
  boton(t('guardar'))));
}
