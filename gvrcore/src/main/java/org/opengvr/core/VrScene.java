package org.opengvr.core;

/** Contenu affiché par le StereoRenderer. Toutes les méthodes sont appelées sur le thread GL. */
public interface VrScene {
    void onGlInit();

    /**
     * Appelé une fois par image, avant le rendu des deux yeux.
     * @param headRotation rotation tête -> monde (3x3 en lignes)
     */
    void onFrame(float[] headRotation);

    void drawEye(int eye, float[] view, float[] projection);

    /** Anticrénelage souhaité (0 = aucun, 2 ou 4 échantillons) ; demande un contexte OpenGL ES 3. */
    default int samples() {
        return 0;
    }

    /** Facteur appliqué à la résolution de rendu par œil (1 = normale). */
    default float renderScale() {
        return 1f;
    }
}
