package com.yowyob.DrissmanBackend.adapter.in.web;

/**
 * Échec d'un appel au Kernel, exprimé dans le vocabulaire de l'application.
 *
 * Les clients Kernel traduisent les erreurs techniques HTTP et les délais dépassés
 * en cette exception : le reste du code n'a donc pas à connaître le détail du transport, et le
 * statut d'origine reste disponible pour le diagnostic.
 */
public class KernelApiException extends RuntimeException {

    private final int status;

    public KernelApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public KernelApiException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /** Statut HTTP renvoyé par le Kernel, ou 504 si la requête n'a pas abouti. */
    public int status() {
        return status;
    }
}
