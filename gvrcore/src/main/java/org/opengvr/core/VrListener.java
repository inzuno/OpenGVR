package org.opengvr.core;

import android.service.vr.VrListenerService;

/**
 * Service « aide à la réalité virtuelle » d'Android. Il ne fait rien lui-même, mais il permet
 * à nos activités d'activer le mode VR standard d'Android (Activity.setVrModeEnabled). Le
 * service Samsung coupe alors son « mode VR persistant » et son écran virtuel MetaScreen,
 * qui captait le pavé et les boutons du casque : ils arrivent ainsi dans nos applications.
 *
 * À autoriser une fois : Paramètres > Applications > Accès spécial > Services d'aide pour la
 * réalité virtuelle (ou par adb : settings put secure enabled_vr_listeners ...).
 */
public class VrListener extends VrListenerService {
}
