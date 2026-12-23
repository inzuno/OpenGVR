package org.opengvr.core.gl;

import android.opengl.GLES20;
import android.opengl.GLES30;

/** Tampon de rendu hors écran pour un œil (couleur + profondeur). */
public class EyeBuffer {
    public final int size;
    public int framebuffer;
    public int texture;
    private int depth;

    // Anticrénelage (ES 3) : rendu dans des tampons multi-échantillons, puis copie dans la texture
    private int msFramebuffer, msColor, msDepth;

    public EyeBuffer(int size) {
        this(size, 0);
    }

    public EyeBuffer(int size, int samples) {
        this.size = size;
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        texture = ids[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        GLES20.glGenRenderbuffers(1, ids, 0);
        depth = ids[0];
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth);
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, size, size);

        GLES20.glGenFramebuffers(1, ids, 0);
        framebuffer = ids[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, texture, 0);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT,
                GLES20.GL_RENDERBUFFER, depth);
        int st = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
        if (st != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw new RuntimeException("Framebuffer incomplet : 0x" + Integer.toHexString(st));
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (samples > 0) {
            createMultisample(samples);
        }
    }

    private void createMultisample(int samples) {
        int[] v = new int[1];
        GLES20.glGetIntegerv(GLES30.GL_MAX_SAMPLES, v, 0);
        int n = Math.min(samples, Math.max(1, v[0]));
        GLES20.glGenRenderbuffers(1, v, 0);
        msColor = v[0];
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, msColor);
        GLES30.glRenderbufferStorageMultisample(GLES20.GL_RENDERBUFFER, n, GLES30.GL_RGBA8, size, size);
        GLES20.glGenRenderbuffers(1, v, 0);
        msDepth = v[0];
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, msDepth);
        GLES30.glRenderbufferStorageMultisample(GLES20.GL_RENDERBUFFER, n, GLES30.GL_DEPTH_COMPONENT24, size, size);
        GLES20.glGenFramebuffers(1, v, 0);
        msFramebuffer = v[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, msFramebuffer);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_RENDERBUFFER, msColor);
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, msDepth);
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            msFramebuffer = 0;   // pas d'anticrénelage possible : rendu direct
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

    /** Copie l'image anticrénelée dans la texture (sans effet si l'anticrénelage est coupé). */
    public void resolve() {
        if (msFramebuffer == 0) {
            return;
        }
        GLES20.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, msFramebuffer);
        GLES20.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, framebuffer);
        GLES30.glBlitFramebuffer(0, 0, size, size, 0, 0, size, size, GLES20.GL_COLOR_BUFFER_BIT, GLES20.GL_NEAREST);
        GLES30.glInvalidateFramebuffer(GLES30.GL_READ_FRAMEBUFFER, 2,
                new int[]{GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_DEPTH_ATTACHMENT}, 0);
    }

    public void release() {
        GLES20.glDeleteTextures(1, new int[]{texture}, 0);
        GLES20.glDeleteRenderbuffers(1, new int[]{depth}, 0);
        GLES20.glDeleteFramebuffers(1, new int[]{framebuffer}, 0);
        if (msFramebuffer != 0) {
            GLES20.glDeleteRenderbuffers(2, new int[]{msColor, msDepth}, 0);
            GLES20.glDeleteFramebuffers(1, new int[]{msFramebuffer}, 0);
        }
    }

    public void bind() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, msFramebuffer != 0 ? msFramebuffer : framebuffer);
        GLES20.glViewport(0, 0, size, size);
    }
}
