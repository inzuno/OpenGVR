package org.opengvr.anato;

import java.util.regex.Pattern;

/** Couleur et matière de chaque structure. */
final class Look {
    static final int PLAIN = 0, FIBRE = 1, BONY = 2, HIDE = 3, WET = 4, PIPE = 5, WHITE = 6, FAT = 7, FUR = 8, HAIR = 9, GLOBE = 10;

    private Look() {
    }

    private static final Object[][] RULES = {
            // motif, couleur, matière
            {"^HRA:skin$", 0xD6A184, HIDE}, {"^HRA:(nipple|areola)", 0x9E5A4A, HIDE}, {"^HRA:fat", 0xE8C878, FAT}, {"^HRA:mammary", 0xE0A08C, WET}, {"^HRA:main_lact", 0xF0D8C0, WET}, {"^HRA:suspensory_ligaments$", 0xE8E4DA, WHITE},
            {"lobe of (left|right) lung|bronchopulm|HRA:hilum(_|$)(?!of)", 0xDC8E8E, WET}, {"cartilage|carina", 0xBCD0DA, WHITE}, {"Pleura", 0xD8B0B8, WET}, {"[Bb]ronch|Trachea|trachea", 0xE6C2B4, WET}, {"nasal cavity|Epiglottis", 0xD88880, WET},
            {"HRA:hilum_of_kidney", 0xD8B490, FAT}, {"renal_pyramid", 0x8C2F2A, WET}, {"renal_papilla", 0xE0B0A0, WET}, {"renal_column|cortex_of_kidney", 0xA8483C, WET}, {"kidney_capsule", 0x8E3A30, WET}, {"calyx|renal_pelvis|reter|bladder|Urethra", 0xE0BE96, WET},
            {"capsule_of_the_liver|^Liver", 0x7E2E24, WET}, {"liver|left_(antero|supero|infero)|right_(antero|postero)|caudate_lobe|quadrate", 0x8E3A2C, WET}, {"ligament_of_liver|falciform|venosum|hepataduodenal", 0xE8D8B8, WHITE}, {"[Gg]allbladder|cystic|bile|hepatic_duct|Bile|hepatopancreatic", 0x5E8A3A, WET},
            {"ancrea", 0xE2B878, WET}, {"mentum|epiploic|Mesoc|Meso-", 0xEBCB7C, FAT}, {"Stomach|Oesophagus", 0xD98878, WET}, {"olon|taenia|caecum|rectum|ppendix|ileocecal", 0xC98A70, WET}, {"ejunum|jejenum|ileum|uodenum|uodenal", 0xE0A08A, WET},
            {"Gingiva|Tongue|palate|pharynx", 0xCF6A66, WET}, {"arotid|ublingual|ubmandibular|gland$|Suprarenal|hyroid|hypophysis|Pineal", 0xD9A070, WET},
            {"ovary", 0xF0DCC8, WET}, {"uterus|cervi|cornua|uterine|fallopian|vagina", 0xD87C84, WET}, {"_ligament|mesos|mesov|pouch", 0xE8C8C0, WHITE}, {"rostat|fibromuscular|seminal|colliculus$|Testis|Epididymis|Ductus|penis|Ejac", 0xD49A8A, WET},
            {"[Tt]hymus", 0xE0A890, WET}, {"[Ss]pleen", 0x7A2A3A, WET}, {"onsil", 0xD07A70, WET}, {"node", 0x7DB85A, WET},
    };
    private static final Pattern[] P = new Pattern[RULES.length];
    private static final Pattern VEIN = Pattern.compile("[Vv]ein|[Vv]ena|[Vv]enous|sinus|[Vv]enae"), PULM = Pattern.compile("[Pp]ulmonary|of (left|right) lung"),
            HEART = Pattern.compile("atrium|ventricle$|papillary"), VALVE = Pattern.compile("leaflet|valve"),
            FASCIA = Pattern.compile("[Ff]ascia|[Rr]etinac|sheath|septum|tract|aponeuro|[Ll]inea|raphe|ligament"), BURSA = Pattern.compile("[Bb]ursa"),
            TOOTH = Pattern.compile("tooth|incisor|canine|molar"), CART = Pattern.compile("[Cc]artilage|meniscus|disc |[Nn]ucleus pulp"),
            WHITEM = Pattern.compile("[Ww]hite matter|callosum|commissure|fornix|tract|fasciculus|peduncle|[Cc]apsul|[Ss]tria"),
            CORTEX = Pattern.compile("[Gg]yr|[Ss]ulc|pole|[Cc]uneus|lobule|Lat_Fis|plane|Insula|[Vv]ermis|Declive|Culmen|Lingula|Flocc|[Tt]onsil of cer|insula|cerebell|Hippoc"),
            GREY = Pattern.compile("nucle|[Pp]utamen|[Pp]allid|[Tt]halam|[Aa]mygd|horn|colliculus|body|[Oo]live|substance|Pons|Medulla|Midbrain|Lentif|Septal|Habenula"),
            FLUID = Pattern.compile("[Vv]entricle|Aqueduct|[Cc]anal|[Cc]horoid"), DURA = Pattern.compile("[Ff]alx|[Tt]entor|dura"),
            EYE = Pattern.compile("Sclera|Retina|Cornea|Iris|Lens|Vitreous|eyeball|Zonular"), NERVE = Pattern.compile("[Nn]erve|branch|plexus|[Tt]runk|[Gg]angli|[Rr]oot|[Cc]ord|equina|ansa|chorda|ramus|Optic");

    static {
        for (int i = 0; i < P.length; i++) P[i] = Pattern.compile((String) RULES[i][0]);
    }

    static void set(Body.Part p, int c, int kind, float jitter) {
        java.util.Random r = new java.util.Random(p.key.hashCode() * 31L);
        float j = 1 + (r.nextFloat() - 0.5f) * jitter, w = (r.nextFloat() - 0.5f) * jitter * 0.6f;
        p.rgb = new float[]{Math.min(1, ((c >> 16) & 255) / 255f * (j + w)), Math.min(1, ((c >> 8) & 255) / 255f * j), Math.min(1, (c & 255) / 255f * (j - w))};
        p.kind = kind;
    }

    static void paint(Body.Part p) {
        String k = p.key;
        switch (p.sys) {
            case Body.MUSCLE:
                if (BURSA.matcher(k).find() || p.mat.equals("Bursa")) set(p, 0x9FC8DC, WET, 0.05f);
                else if (p.mat.equals("Cartilage")) set(p, 0xBCD0DA, WHITE, 0.05f);
                else if (p.mat.equals("Tendon") || p.mat.equals("Fascia") || p.mat.equals("Ligament") || p.mat.equals("Articular capsule")) set(p, 0xDDD3C2, WHITE, 0.08f);
                else set(p, 0xAE382E, FIBRE, 0.2f);
                return;
            case Body.BONE:
                if (TOOTH.matcher(k).find()) set(p, 0xF4F0E6, WET, 0.03f);
                else if (CART.matcher(k).find() || p.mat.equals("Cartilage")) set(p, 0xBFD2DA, WHITE, 0.06f);
                else set(p, 0xE4D8BA, BONY, 0.09f);
                return;
            case Body.JOINT:
                if (CART.matcher(k).find()) set(p, 0xAFCBD8, WHITE, 0.08f);
                else if (p.mat.equals("Fat")) set(p, 0xE8C878, FAT, 0.05f);
                else set(p, 0xD8D2BE, WHITE, 0.1f);
                return;
            case Body.VESSEL: {
                boolean vein = VEIN.matcher(k).find() || p.mat.contains("vein") || p.mat.equals("Vein"), pul = PULM.matcher(k).find();
                if (VALVE.matcher(k).find()) set(p, 0xEEDCC8, WHITE, 0.05f);
                else if (HEART.matcher(k).find()) set(p, 0x9C2C2A, FIBRE, 0.12f);
                else set(p, vein != pul ? 0x3C5AA8 : 0xC02A24, PIPE, 0.1f);
                return;
            }
            case Body.NERVE:
                if (EYE.matcher(k).find()) {
                    set(p, k.contains("Iris") ? 0x5A7FA0 : k.contains("Retina") ? 0xD07850 : k.contains("Lens") || k.contains("Vitreous") || k.contains("Cornea") ? 0xBFD8E4 : 0xF0ECE4, WET, 0.02f);
                } else if (k.contains("acrimal")) set(p, 0xD9A070, WET, 0.05f);
                else if (FLUID.matcher(k).find()) set(p, 0x6FB4D8, WET, 0.05f);
                else if (DURA.matcher(k).find()) set(p, 0xCFC4B4, WHITE, 0.04f);
                else if (NERVE.matcher(k).find()) set(p, 0xE8C84C, WHITE, 0.1f);
                else if (WHITEM.matcher(k).find()) set(p, 0xEFE4D2, WHITE, 0.05f);
                else if (CORTEX.matcher(k).find()) set(p, 0xD9A39A, WET, 0.2f);
                else if (GREY.matcher(k).find()) set(p, 0xB98AA0, WET, 0.25f);
                else set(p, 0xE0C060, WHITE, 0.1f);
                return;
            default:
                for (int i = 0; i < P.length; i++) {
                    if (P[i].matcher(k).find()) {
                        set(p, (Integer) RULES[i][1], (Integer) RULES[i][2], 0.14f);
                        return;
                    }
                }
                set(p, Body.SYS_COLOR[p.sys] & 0xFFFFFF, WET, 0.12f);
        }
    }
}
