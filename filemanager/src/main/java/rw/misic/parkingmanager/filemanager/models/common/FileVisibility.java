package rw.misic.parkingmanager.filemanager.models.common;

public enum FileVisibility {
    /** Anyone with the id can read via the content endpoint; no auth required. */
    PUBLIC,
    /** Access gated by the configured matrix (owner + role rules). */
    PRIVATE
}
