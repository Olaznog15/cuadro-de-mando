import { elegirIdioma, verClave, verConfigurar, verEntrar } from './acceso.js';
import { mostrarAnuncios, verAgenda } from './agenda.js';
import { verAjustes } from './ajustes.js';
import { verAutomatico } from './automatico.js';
import { intentar, pedir, sesion, t } from './comun.js';
import { verCuadro } from './cuadro.js';
import { el } from './dom.js';
import { verEstructura } from './estructura.js';
import { verEstrategia } from './estrategia.js';
import { verOrganizacion } from './fichas.js';
import { olvidarFiltro } from './filtro.js';
import { verMedir } from './medir.js';
import { verMejora } from './mejora.js';
import { verUsuarios } from './usuarios.js';

/** Dirección de cada pantalla, permiso que necesita y función que la dibuja. */
const PANTALLAS = {
  cuadro: ['VER', verCuadro],
  // Se cargan al abrirlas porque llevan la biblioteca de gráficos.
  paneles: ['VER', async () => (await import('./paneles.js')).verPaneles()],
  informes: ['VER', async () => (await import('./informes.js')).verInformes()],
  consultas: ['VER', async () => (await import('./consultas.js')).verConsultas()],
  estrategia: ['VER', verEstrategia], mejora: ['VER', verMejora], agenda: ['VER', verAgenda], medir: ['MEDIR', verMedir], estructura: ['EDITAR', verEstructura],
  organizacion: ['EDITAR', verOrganizacion], usuarios: ['ADMINISTRAR', verUsuarios],
  automatico: ['ADMINISTRAR', verAutomatico],
  ajustes: ['ADMINISTRAR', verAjustes], clave: ['VER', verClave],
};
const cabecera = document.querySelector('header');

async function iniciar() {
  const estado = await pedir('estado');
  const { usuario } = estado;
  sesion.usuario = usuario;
  cabecera.hidden = !usuario;
  if (!estado.configurado) return verConfigurar(iniciar);
  if (!usuario) return verEntrar(iniciar);
  document.querySelector('#quien').textContent = usuario.nombre;
  await navegar();
}

async function navegar() {
  if (!sesion.usuario) return;
  const pedida = location.hash.slice(1).split('/')[0];
  const permitidas = Object.keys(PANTALLAS).filter(p => sesion.usuario.permisos.includes(PANTALLAS[p][0]));
  const actual = permitidas.includes(pedida) ? pedida : 'cuadro';
  cabecera.querySelector('nav').replaceChildren(...permitidas.map(p =>
    el('a', { href: '#' + p, 'aria-current': p === actual && 'page' }, t(p))));
  await intentar(PANTALLAS[actual][1]);
  await intentar(mostrarAnuncios);
}

document.title = t('aplicacion');
document.querySelector('#titulo').textContent = t('aplicacion');
document.querySelector('#idioma').append(elegirIdioma());
document.querySelector('#salir').textContent = t('salir');
document.querySelector('#salir').addEventListener('click', () => intentar(async () => {
  await pedir('salir', {});
  olvidarFiltro();
  document.querySelector('#anuncios').hidden = true;
  await iniciar();
}));
addEventListener('hashchange', navegar);
addEventListener('sesioncaducada', () => intentar(iniciar));
await intentar(iniciar);
