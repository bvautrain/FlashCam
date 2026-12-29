# FlashCam 1.3.0

Application Android minimaliste conçue pour être sélectionnée comme application
caméra sur GrapheneOS / Android. Le raccourci caméra matériel peut ainsi lancer
la torche directement.

## Interface 1.3.0

- Interface sombre, sobre et dimensionnée en dp pour les écrans Android.
- Lampe dessinée en vectoriel, vue de face, selon la référence fournie : tête
  horizontale, faisceau en trois traits, épaulement conique et poignée verticale.
- Aucun PNG, aucune photographie et aucune illustration bitmap.
- Bouton principal sans pictogramme, avec libellé centré.
- Curseur d'intensité matériel lorsque le téléphone expose plusieurs niveaux.
- Icône d'application vectorielle assortie, avec variante monochrome Android 13+.

## Fonctionnement

- Déclare les actions `STILL_IMAGE_CAMERA` et `STILL_IMAGE_CAMERA_SECURE`.
- Allume automatiquement le flash LED à chaque lancement.
- N'ouvre aucun aperçu caméra et ne prend aucune photo.
- Utilise `CameraManager.setTorchMode()` et, lorsque le matériel le permet,
  `CameraManager.turnOnTorchWithStrengthLevel()` sur Android 13+.
- La touche Retour éteint la LED avant de quitter.
- Aucune connexion réseau, publicité, analytics, stockage ou microphone.

## Permission

Android exige l'autorisation `CAMERA` pour commander la LED avec
`CameraManager`. FlashCam ne démarre pas la caméra et ne lit aucune image ;
la permission sert uniquement au contrôle du flash matériel.

## Compiler

Ouvrir le dossier `FlashCam` dans Android Studio (AGP 8.7.3, SDK Android 35,
JDK 17), laisser Gradle synchroniser puis lancer **Build > Build APK(s)**.
Le fichier debug est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

## Licence

GNU General Public License v3.0. Voir `LICENSE` et `NOTICE`.
