/** Como pedir, pero lo que llega es un archivo. */
export async function pedirArchivo(ruta) {
  const respuesta = await fetch('api/' + ruta);
  if (respuesta.ok) return respuesta.blob();
  throw Object.assign(new Error((await respuesta.json()).error), { codigo: respuesta.status });
}

/** Pide datos a la aplicación. Un archivo se envía tal cual. Si algo va mal, lanza un Error con el mensaje para la persona. */
export async function pedir(ruta, datos) {
  let respuesta;
  try {
    respuesta = await fetch('api/' + ruta, datos === undefined ? {} : {
      method: 'POST',
      headers: { 'Content-Type': datos instanceof Blob ? 'application/octet-stream' : 'application/json', 'X-Cuadro': '1' },
      body: datos instanceof Blob ? datos : JSON.stringify(datos),
    });
  } catch {
    throw new Error('No se puede conectar con la aplicación');
  }
  const contenido = await respuesta.json();
  if (respuesta.ok) return contenido;
  throw Object.assign(new Error(contenido.error), { codigo: respuesta.status });
}
