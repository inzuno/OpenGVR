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
}
