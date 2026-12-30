document.documentElement.dataset.estilo = localStorage.getItem('estilo') ?? 'a'; // TEMPORAL
/** Para añadir un idioma, copia textos/en.json, tradúcelo y ponlo aquí. */
export const IDIOMAS = {
  es: 'Español', en: 'English', de: 'Deutsch', fr: 'Français', it: 'Italiano', pt: 'Português', 'pt-BR': 'Português (Brasil)',
  ru: 'Русский', ar: 'العربية', ja: '日本語', zh: '简体中文', 'zh-TW': '繁體中文',
};

const GUARDADO = 'idioma';
const delNavegador = navigator.languages.flatMap(i => [i.replace(/^zh-(Hant.*|HK|MO)$/, 'zh-TW'), i.slice(0, 2)]);
export const idioma = [localStorage.getItem(GUARDADO), ...delNavegador].find(i => i in IDIOMAS) ?? 'en';
/** Para escribir números y fechas; en árabe, con las mismas cifras que el resto de la interfaz. */
export const formato = idioma === 'ar' ? 'ar-u-nu-latn' : idioma;
const textos = await (await fetch(`textos/${idioma}.json`)).json();
document.documentElement.lang = idioma;
document.documentElement.dir = idioma === 'ar' ? 'rtl' : 'ltr';

export function cambiarIdioma(nuevo) {
  localStorage.setItem(GUARDADO, nuevo);
  location.reload();
}

/** Las frases de los otros idiomas con partes que cambian, de la más concreta a la más general. */
const plantillas = Object.keys(textos).filter(c => c.includes('{0}')).sort((a, b) => b.length - a.length)
  .map(c => [new RegExp('^' + c.split(/\{\d\}/).map(x => x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('(.*)') + '$', 's'), textos[c]]);

const poner = (texto, datos) => texto.replace(/\{(\d)\}/g, (hueco, i) => datos[i] ?? hueco);

/** Texto en el idioma de la persona. {0}, {1}... se sustituyen por los datos. */
export const t = (clave, ...datos) => poner(textos[clave] ?? clave, datos);

/** Traduce un mensaje que el programa ha escrito en español. Textos.java hace lo mismo con los correos. */
export function traducir(mensaje) {
  if (mensaje in textos) return textos[mensaje];
  for (const [patron, texto] of plantillas) {
    const partes = mensaje.match(patron);
    if (partes) return poner(texto, partes.slice(1).map(p => textos['campo_' + p] ?? traducir(p)));
  }
  return mensaje;
}

export const numero = new Intl.NumberFormat(formato, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const DIA = new Intl.DateTimeFormat(formato, { dateStyle: 'medium', timeZone: 'UTC' });
const DIA_CORTO = new Intl.DateTimeFormat(formato, { day: '2-digit', month: '2-digit', timeZone: 'UTC' });
const MOMENTO = new Intl.DateTimeFormat(formato, { dateStyle: 'medium', timeStyle: 'short' });
/** @param iso AAAA-MM-DD */
export const fecha = iso => DIA.format(new Date(iso));
export const fechaCorta = iso => DIA_CORTO.format(new Date(iso));
/** @param segundos desde 1970 */
export const momento = segundos => MOMENTO.format(new Date(segundos * 1000));
/** Hoy en este equipo, AAAA-MM-DD. */
export const hoy = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60_000).toISOString().slice(0, 10);
