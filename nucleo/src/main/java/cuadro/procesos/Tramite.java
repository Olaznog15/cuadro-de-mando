package cuadro.procesos;

/** Lo que se aprueba con un proceso. Los procesos y sus datos conservan los nombres de bamboobsc. */
public enum Tramite {
    PDCA("PDCAProjectProcess", "pdcaOid"), EVALUACION("DFProjectPublishProcess", "projectOid");

    final String proceso;
    final String dato;

    Tramite(String proceso, String dato) {
        this.proceso = proceso;
        this.dato = dato;
    }
}
