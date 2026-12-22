# Serveur sécurisé de Luna

Ce Worker fait le relais entre l'application Android et l'API OpenAI. La clé OpenAI reste dans les secrets Cloudflare et n'est jamais intégrée à l'APK ni au dépôt.

## Secrets GitHub à créer

Dans **Settings → Secrets and variables → Actions → New repository secret**, créer :

- `CLOUDFLARE_API_TOKEN` : jeton Cloudflare autorisé à gérer et déployer les Workers.
- `CLOUDFLARE_ACCOUNT_ID` : identifiant du compte Cloudflare.
- `OPENAI_API_KEY` : clé API créée dans le tableau de bord OpenAI Platform.
- `LUNA_ACCESS_TOKEN` : secret aléatoire long (au moins 32 octets aléatoires). Ne jamais le publier ni le coller dans une conversation.

Créer un jeton Cloudflare avec les permissions nécessaires pour déployer des Workers et gérer leurs secrets. Ne pas utiliser une clé globale de compte.

## Déploiement

Lancer manuellement le workflow **Deploy Luna secure API** depuis l'onglet Actions. Le Worker sera publié à l'adresse :

`https://luna-rappelle-moi-api.<ton-sous-domaine>.workers.dev`

Le sous-domaine exact est celui du compte Cloudflare. Vérifier le déploiement en ouvrant `/health` à la fin de cette adresse.

## Application Android

Dans les réglages de Luna, renseigner l'URL du Worker et le même `LUNA_ACCESS_TOKEN`. L'application chiffre le code d'accès sur l'appareil. Les souvenirs ne sont jamais inclus dans la requête envoyée à ce Worker : seule la question générale est transmise.

## Modèle et coût

Le Worker utilise `gpt-6-luna` via l'API Responses. La facturation de l'API est distincte de l'abonnement ChatGPT. Surveiller les dépenses et définir une limite de budget dans OpenAI Platform.
