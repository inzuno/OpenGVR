package org.opengvr.exo;

import java.util.ArrayList;
import java.util.List;

/** Modèle articulé : os, maillage commun (un os par sommet), zones touchables et pièces détachables. */
class Rig {
    static final int MAX_BONES = 20;

    static class Hit {
        int bone, part;
        float x, y, z, r;
    }

    static class Part {
        String name;
        int bone;
        float hp;            // fraction des points de vie de l'ennemi
        float mult = 1;      // multiplicateur de dégâts (point faible > 1, blindage < 1)
        boolean detach, crit, armor;
    }

    String name;
    int bones;
    final int[] parent = new int[MAX_BONES];
    final float[][] pivot = new float[MAX_BONES][3];
    final Mesh mesh = new Mesh();
    final List<Hit> hits = new ArrayList<>();
    final List<Part> parts = new ArrayList<>();
    /** Hauteur de repos de l'os racine au-dessus du sol (0 = volant : position libre). */
    float rest;
    float height = 1.8f, radius = 1;
    /** Humanoïde (jambes droites) : démarche différente des autres bipèdes. */
    boolean human;
    /** Os et point (repère de l'os) d'où partent les tirs. */
    int gunBone, gunBone2 = -1;
    float[] muzzle = {0, 0, 0.3f}, muzzle2 = {0, 0, 0.3f};

    int bone(int par, float x, float y, float z) {
        parent[bones] = par;
        pivot[bones] = new float[]{x, y, z};
        mesh.bone(bones);
        return bones++;
    }

    int part(String name, int bone, float hp, float mult, boolean detach) {
        Part p = new Part();
        p.name = name;
        p.bone = bone;
        p.hp = hp;
        p.mult = mult;
        p.detach = detach;
        p.crit = mult > 1.4f;
        p.armor = mult < 0.5f;
        parts.add(p);
        return parts.size() - 1;
    }

    void hit(int bone, int part, float x, float y, float z, float r) {
        Hit h = new Hit();
        h.bone = bone;
        h.part = part;
        h.x = x;
        h.y = y;
        h.z = z;
        h.r = r;
        hits.add(h);
    }

    boolean under(int bone, int root) {
        for (int b = bone; b >= 0; b = parent[b]) {
            if (b == root) return true;
        }
        return false;
    }
}
