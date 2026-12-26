package org.opengvr.bino;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Ce que montrait une photo : orientation de la caméra, champ, lieux et lignes de crête. Rangé dans le JPEG
 * lui-même (bloc XMP), pour retrouver les noms plus tard, sans réseau et sans autre fichier.
 */
public class PhotoData {
    private static final String NS = "urn:opengvr:bino:1.0", TAG = "bino:Paysage";
    private static final byte[] XMP = "http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.US_ASCII);
    private static final int ROOM = 64000;   // un bloc JPEG ne dépasse pas 65 533 octets

    public double lat = Double.NaN, lon;
    public float eye;
    /** Décor → caméra (3×3 en lignes ; x à droite, y en haut, -z devant), image à l'endroit. */
    public float[] view = new float[9];
    /** Tangente du demi-champ du grand côté de l'image. */
    public float tan;
    public boolean aligned;
    public long time;
    public List<Place> places = new ArrayList<>();
    /** Segments de crête : rayon (0,1°), hauteurs de début et de fin (0,01°), distance (0,1 km), horizon. */
    public short[] crests = new short[0];

    static PhotoData of(Panorama p, float[] view, float tan, boolean aligned) {
        PhotoData d = new PhotoData();
        d.view = view;
        d.tan = tan;
        d.aligned = aligned;
        d.time = System.currentTimeMillis();
        if (p == null) {
            return d;   // paysage pas encore calculé : la photo garde au moins son orientation
        }
        d.fill(p, false);
        return d;
    }

    /** Orientation : cap, hauteur et inclinaison de la caméra (degrés). */
    float[] angles() {
        float[] f = {-view[6], -view[7], -view[8]};
        double az = Math.toDegrees(Math.atan2(f[0], -f[2])), el = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, f[1]))));
        float[] r = Geo.dir(az + 90, 0), u = Geo.dir(az, el + 90);
        double roll = Math.atan2(view[0] * u[0] + view[1] * u[1] + view[2] * u[2], view[0] * r[0] + view[1] * r[1] + view[2] * r[2]);
        return new float[]{(float) az, (float) el, (float) Math.toDegrees(roll)};
    }

    void orient(double az, double el, double roll) {
        float[] f = Geo.dir(az, el), r = Geo.dir(az + 90, 0), u = Geo.dir(az, el + 90);
        float c = (float) Math.cos(Math.toRadians(roll)), s = (float) Math.sin(Math.toRadians(roll));
        float[] m = new float[9];
        for (int i = 0; i < 3; i++) {
            m[i] = c * r[i] + s * u[i];
            m[3 + i] = -s * r[i] + c * u[i];
            m[6 + i] = -f[i];
        }
        view = m;
    }

    /**
     * Lieux et crêtes d'après un panorama calculé ; l'orientation de la photo ne change pas.
     * @param around tout le tour d'horizon (pendant le calage d'une photo importée), sinon ce que montre la photo
     */
    void fill(Panorama p, boolean around) {
        lat = p.lat;
        lon = p.lon;
        eye = p.eye;
        List<Place> l = new ArrayList<>();
        for (Place q : p.places) {
            if (q.visible && !(around && q.isLine()) && l.size() < (around ? 1500 : 250) && (around || near(q.az, q.el, 20))) {
                l.add(q);
            }
        }
        places = l;
        collect(p, around ? 1000 : 20);
    }

    /** Dans l'image, ou à moins de margin degrés du bord (de quoi recaler la photo après coup). */
    private boolean near(double az, double el, double margin) {
        float[] v = Align.mul(view, Geo.dir(az, el));
        if (margin > 360) {
            return true;
        }
        double half = Math.toDegrees(Math.atan(tan)) + margin;
        return Math.toDegrees(Math.atan2(Math.abs(v[0]), -v[2])) < half && Math.toDegrees(Math.atan2(Math.abs(v[1]), -v[2])) < half;
    }

    private void collect(Panorama p, double margin) {
        float[] s = p.segments;
        ByteBuffer b = ByteBuffer.allocate(s.length * 2);
        for (int i = 0; i < s.length; i += 5) {
            if (near(s[i] / 10, s[i + 1], margin)) {
                b.putShort((short) s[i]).putShort((short) Math.round(s[i + 1] * 100)).putShort((short) Math.round(s[i + 2] * 100))
                        .putShort((short) Math.round(s[i + 3] * 10)).putShort((short) s[i + 4]);
            }
        }
        crests = new short[b.position() / 2];
        b.flip();
        b.asShortBuffer().get(crests);
    }

    // --- Texte ---

    private String pack() throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1).put("t", time).put("tan", tan).put("recale", aligned).put("oeil", eye);
            if (lat == lat) {
                o.put("lat", lat).put("lon", lon);
            }
            JSONArray m = new JSONArray();
            for (float f : view) {
                m.put(f);
            }
            o.put("vue", m);
            JSONArray l = new JSONArray();
            for (Place p : places) {
                l.put(new JSONArray().put(p.kind).put(p.what).put(p.name).put(Math.round(p.az * 1000) / 1000.0)
                        .put(Math.round(p.el * 1000) / 1000.0).put(Math.round(p.dist)).put(Math.round(p.alt)).put(p.wiki)
                        .put(Math.round(p.score * 100) / 100.0).put(Math.round(p.lat * 1e5) / 1e5).put(Math.round(p.lon * 1e5) / 1e5)
                        .put(p.population));
            }
            o.put("lieux", l);
            // Écarts entre valeurs voisines : se compresse bien mieux
            ByteBuffer b = ByteBuffer.allocate(crests.length * 2);
            for (int k = 0; k < 5; k++) {
                short prev = 0;
                for (int i = k; i < crests.length; i += 5) {
                    b.putShort((short) (crests[i] - prev));
                    prev = crests[i];
                }
            }
            o.put("cretes", Base64.encodeToString(zip(b.array()), Base64.NO_WRAP));
            return Base64.encodeToString(zip(o.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private static PhotoData unpack(String s) throws IOException {
        try {
            JSONObject o = new JSONObject(new String(unzip(Base64.decode(s, Base64.DEFAULT)), StandardCharsets.UTF_8));
            PhotoData d = new PhotoData();
            d.time = o.optLong("t");
            d.tan = (float) o.getDouble("tan");
            d.aligned = o.optBoolean("recale");
            d.eye = (float) o.optDouble("oeil", 0);
            d.lat = o.optDouble("lat", Double.NaN);
            d.lon = o.optDouble("lon", 0);
            for (int i = 0; i < 9; i++) {
                d.view[i] = (float) o.getJSONArray("vue").getDouble(i);
            }
            JSONArray l = o.getJSONArray("lieux");
            for (int i = 0; i < l.length(); i++) {
                JSONArray a = l.getJSONArray(i);
                Place p = new Place();
                p.kind = Math.max(0, Math.min(Place.KINDS - 1, a.getInt(0)));
                p.what = a.getString(1);
                p.name = a.getString(2);
                p.az = a.getDouble(3);
                p.el = (float) a.getDouble(4);
                p.dist = a.getDouble(5);
                p.alt = (float) a.getDouble(6);
                p.wiki = a.getString(7);
                p.score = (float) a.getDouble(8);
                p.lat = a.getDouble(9);
                p.lon = a.getDouble(10);
                p.population = a.getLong(11);
                p.visible = true;
                d.places.add(p);
            }
            byte[] z = unzip(Base64.decode(o.getString("cretes"), Base64.DEFAULT));
            ByteBuffer b = ByteBuffer.wrap(z);
            d.crests = new short[z.length / 10 * 5];
            for (int k = 0; k < 5; k++) {
                short prev = 0;
                for (int i = k; i < d.crests.length; i += 5) {
                    prev += b.getShort();
                    d.crests[i] = prev;
                }
            }
            return d;
        } catch (JSONException | RuntimeException e) {
            throw new IOException("informations illisibles", e);
        }
    }

    private static byte[] zip(byte[] in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(o)) {
            z.write(in);
        }
        return o.toByteArray();
    }

    /** Taille limitée : une photo reçue d'ailleurs ne doit pas pouvoir remplir la mémoire. */
    private static byte[] unzip(byte[] in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream z = new GZIPInputStream(new ByteArrayInputStream(in))) {
            byte[] b = new byte[8192];
            int n;
            while ((n = z.read(b)) > 0) {
                o.write(b, 0, n);
                if (o.size() > 4_000_000) {
                    throw new IOException("informations trop volumineuses");
                }
            }
        }
        return o.toByteArray();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replaceAll("[\\x00-\\x1F]", " ");
    }

    private byte[] packet() throws IOException {
        StringBuilder b = new StringBuilder("<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>"
                + "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
                + "<rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:bino=\"" + NS + "\">");
        // Mots-clés lisibles par les logiciels de photo : lieux réellement dans l'image, les plus marquants d'abord
        b.append("<dc:subject><rdf:Bag>");
        int n = 0;
        for (Place p : places) {
            if (n < 20 && near(p.az, p.el, 0)) {
                b.append("<rdf:li>").append(esc(p.name)).append("</rdf:li>");
                n++;
            }
        }
        b.append("</rdf:Bag></dc:subject><").append(TAG).append('>').append(pack()).append("</").append(TAG).append('>')
                .append("</rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>");
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    // --- JPEG ---

    /** Renvoie la photo avec ces informations dedans (elles remplacent celles d'avant). */
    public byte[] write(byte[] jpeg) throws IOException {
        byte[] x = packet();
        while (x.length > ROOM) {
            // Trop de détails : crêtes proches ou intermédiaires puis lieux les moins importants laissés de côté
            if (crests.length > 0) {
                thin();
            } else if (places.size() > 20) {
                places = new ArrayList<>(places.subList(0, places.size() * 2 / 3));
            } else {
                throw new IOException("trop d'informations");
            }
            x = packet();
        }
        if (jpeg.length < 4 || (jpeg[0] & 255) != 0xFF || (jpeg[1] & 255) != 0xD8) {
            throw new IOException("ce n'est pas un JPEG");
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream(jpeg.length + x.length + 64);
        o.write(jpeg, 0, 2);
        int i = 2;
        boolean done = false;
        while (i + 4 <= jpeg.length && (jpeg[i] & 255) == 0xFF) {
            int marker = jpeg[i + 1] & 255, len = (jpeg[i + 2] & 255) << 8 | jpeg[i + 3] & 255;
            boolean header = marker == 0xE0 || marker == 0xE1;
            if (!header && !done) {
                int l = x.length + XMP.length + 2;
                o.write(0xFF);
                o.write(0xE1);
                o.write(l >> 8);
                o.write(l);
                o.write(XMP);
                o.write(x);
                done = true;
            }
            if (marker == 0xDA || i + 2 + len > jpeg.length) {
                break;
            }
            if (marker != 0xE1 || !starts(jpeg, i + 4, XMP)) {
                o.write(jpeg, i, len + 2);
            }
            i += len + 2;
        }
        if (!done) {
            throw new IOException("JPEG inattendu");
        }
        o.write(jpeg, i, jpeg.length - i);
        return o.toByteArray();
    }

    private void thin() {
        int inner = 0;
        for (int i = 4; i < crests.length; i += 5) {
            inner += crests[i] == 0 ? 1 : 0;
        }
        short[] s = new short[crests.length];
        int n = 0;
        for (int i = 0, k = 0; i < crests.length; i += 5) {
            if (crests[i + 4] == 1 && inner > 0 || crests[i + 4] == 0 && inner > 100 && k++ % 4 < 3) {
                System.arraycopy(crests, i, s, n, 5);
                n += 5;
            }
        }
        crests = java.util.Arrays.copyOf(s, n);
    }

    private static boolean starts(byte[] d, int at, byte[] with) {
        if (at + with.length > d.length) {
            return false;
        }
        for (int i = 0; i < with.length; i++) {
            if (d[at + i] != with[i]) {
                return false;
            }
        }
        return true;
    }

    /** Informations rangées dans une photo, ou null si elle n'en a pas. */
    public static PhotoData read(byte[] jpeg) throws IOException {
        int i = 2;
        while (i + 4 <= jpeg.length && (jpeg[i] & 255) == 0xFF && (jpeg[i + 1] & 255) != 0xDA) {
            int len = (jpeg[i + 2] & 255) << 8 | jpeg[i + 3] & 255;
            if ((jpeg[i + 1] & 255) == 0xE1 && starts(jpeg, i + 4, XMP) && i + 2 + len <= jpeg.length) {
                String s = new String(jpeg, i + 4 + XMP.length, len - 2 - XMP.length, StandardCharsets.UTF_8);
                int a = s.indexOf("<" + TAG + ">"), b = s.indexOf("</" + TAG + ">");
                if (a >= 0 && b > a) {
                    return unpack(s.substring(a + TAG.length() + 2, b));
                }
            }
            i += len + 2;
        }
        return null;
    }
}
