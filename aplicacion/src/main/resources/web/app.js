import { verClave, verConfigurar, verEntrar } from './acceso.js';
import { intentar, pedir, t } from './comun.js';
import { olvidarFiltro, verCuadro } from './cuadro.js';
import { el } from './dom.js';
import { verEstructura } from './estructura.js';
import { verOrganizacion } from './fichas.js';
import { verMedir } from './medir.js';
import { verUsuarios } from './usuarios.js';

/** Dirección de cada pantalla, permiso que necesita y función que la dibuja. */
const PANTALLAS = {
  cuadro: ['VER', verCuadro], medir: ['MEDIR', verMedir], estructura: ['EDITAR', verEstructura],
  organizacion: ['EDITAR', verOrganizacion], usuarios: ['ADMINISTRAR', verUsuarios], clave: ['VER', verClave],
};
const cabecera = document.querySelector('header');
let usuario = null;

async function iniciar() {
  const estado = await pedir('estado');
  usuario = estado.usuario;
  cabecera.hidden = !usuario;
  if (!estado.configurado) return verConfigurar(iniciar);
  if (!usuario) return verEntrar(iniciar);
  document.querySelector('#quien').textContent = usuario.nombre;
  await navegar();
}

async function navegar() {
  if (!usuario) return;
  const permitidas = Object.keys(PANTALLAS).filter(p => usuario.permisos.includes(PANTALLAS[p][0]));
  const actual = permitidas.includes(location.hash.slice(1)) ? location.hash.slice(1) : 'cuadro';
  cabecera.querySelector('nav').replaceChildren(...permitidas.map(p =>
    el('a', { href: '#' + p, 'aria-current': p === actual && 'page' }, t(p))));
  await intentar(PANTALLAS[actual][1]);
}

document.querySelector('#salir').textContent = t('salir');
document.querySelector('#salir').addEventListener('click', () => intentar(async () => {
  await pedir('salir', {});
  olvidarFiltro();
  await iniciar();
}));
addEventListener('hashchange', navegar);
addEventListener('sesioncaducada', () => intentar(iniciar));
await intentar(iniciar);
