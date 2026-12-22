# Luna-Rappelle-moi

Application Android de mémoire personnelle locale.

## Architecture actuelle

- Les souvenirs sont conservés dans la base Room sur le téléphone.
- La recherche locale est prioritaire.
- Les questions identifiées comme personnelles restent sur l'appareil.
- Seules les questions générales, sans souvenir local correspondant, peuvent être envoyées au serveur sécurisé Cloudflare Worker.
- Le serveur utilise l'API OpenAI Responses avec le modèle économique `gpt-6-luna`.
- La clé OpenAI est stockée comme secret côté serveur, jamais dans l'APK ni dans ce dépôt.
- Le code d'accès du serveur est chiffré sur l'appareil.

## Déploiement du serveur

Voir [worker/README.md](worker/README.md) pour configurer les secrets GitHub et déployer le Worker.
