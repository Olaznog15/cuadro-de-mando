package cuadro.web;

import cuadro.seguridad.Usuarios.Usuario;
import jakarta.servlet.http.HttpServletRequest;

/** @param usuario null solo en las rutas públicas */
record Peticion(HttpServletRequest http, Datos datos, Usuario usuario) {}
