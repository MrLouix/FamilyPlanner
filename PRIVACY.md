# Politique de confidentialité — Family planner

*Dernière mise à jour : 9 décembre 2026*

Family planner est une application gratuite et open source. Elle n'a **aucun serveur** : le développeur ne reçoit, ne stocke et ne voit aucune de vos données. L'application dialogue directement, depuis votre téléphone, avec les API de Google.

## Données Google consultées

À la connexion, l'application accède aux données suivantes de votre compte Google :

- **Identité** : votre adresse e-mail, votre nom et votre photo de profil, pour vous identifier dans l'application.
- **Google Agenda** (scope `https://www.googleapis.com/auth/calendar`), uniquement après votre autorisation sur l'écran de consentement de Google :
  - la liste de vos agendas, pour retrouver les agendas du planning familial ;
  - les événements de ces agendas (types de journée, notes, configuration de la famille), que l'application lit, crée, modifie et supprime ;
  - les agendas eux-mêmes, que l'application crée, renomme et supprime (les agendas « FamilyPlanner ») ;
  - les paramètres de partage de ces agendas, qu'un administrateur lit et modifie pour donner ou retirer l'accès à un membre de la famille ;
  - les événements de l'agenda Google des jours fériés (lecture seule).

L'application ne lit pas les événements de vos autres agendas au-delà de ce que ses fonctions exigent, et n'accède jamais à Gmail, Drive, Contacts ni à aucun autre service Google. Elle ne reçoit aucune donnée Google agrégée ou anonymisée : uniquement vos propres données brutes.

## Utilisation des données

Les données Google servent uniquement à fournir les fonctions de l'application visibles par l'utilisateur : afficher et modifier le planning familial, importer les jours fériés et les vacances scolaires, partager le planning avec la famille et l'afficher hors ligne. Elles ne servent ni à la publicité, ni au profilage, ni au crédit, ni à aucun autre usage, et ne sont pas utilisées pour développer, améliorer ou entraîner des modèles d'IA/ML. L'application n'utilise aucun modèle d'IA/ML.

## Partage et transfert

- **Personne ne reçoit vos données Google de notre part.** Il n'y a ni serveur du développeur, ni régie publicitaire, ni courtier de données, ni outil de statistiques ou de rapport de plantage.
- Les agendas que vous partagez avec d'autres membres de la famille sont visibles par eux, selon les droits Google Agenda que vous leur accordez. Le partage est une action explicite d'un administrateur.
- Pour importer les vacances scolaires, l'application d'un administrateur interroge le service de données ouvertes de l'Éducation nationale (`data.education.gouv.fr`) avec une zone scolaire (A, B ou C) et une date. **Aucune donnée Google n'est envoyée** dans cette requête.

## Protection

- Tous les échanges avec Google passent par HTTPS.
- L'application n'a aucun serveur et ne conserve aucune donnée Google en dehors de votre compte Google et de votre téléphone.
- Le jeton d'accès Google est obtenu à la demande auprès des services Google Play ; il n'est ni copié, ni journalisé, ni envoyé ailleurs.
- Le cache local est dans le stockage privé de l'application, sur votre appareil (illisible par les autres applications), et la sauvegarde Android est désactivée pour l'application.
- L'accès se limite aux autorisations que vous accordez, et vous pouvez le retirer à tout moment.

## Conservation et suppression

- **Données Google Agenda** : elles restent dans votre compte Google tant que vous les conservez. Le développeur n'en détient aucune copie.
- **Cache local** : une copie des derniers mois consultés est conservée sur votre appareil pour l'affichage hors ligne. Elle est effacée à la déconnexion ou à la désinstallation.
- **Pour supprimer les données du planning** : supprimez les agendas « FamilyPlanner » dans Google Agenda.
- **Pour couper tout accès** : retirez l'application sur <https://myaccount.google.com/permissions>. Elle ne peut alors plus rien lire ni écrire dans votre compte.
- Le développeur ne stockant rien, il n'y a rien à supprimer de notre côté. Vous pouvez aussi nous écrire (voir Contact) pour toute demande.

## Utilisation limitée (Limited Use)

L'utilisation et le transfert vers toute autre application des informations reçues des API Google respectent la [politique relative aux données utilisateur des services d'API Google](https://developers.google.com/terms/api-services-user-data-policy), y compris les exigences d'utilisation limitée. En particulier :

- les données Google servent uniquement à fournir ou améliorer les fonctions de l'application visibles par l'utilisateur ;
- elles ne sont ni transférées ni vendues à des tiers, sauf si c'est nécessaire pour fournir ces fonctions, pour respecter la loi, ou dans le cadre d'une fusion ou acquisition avec information préalable ;
- elles ne servent ni à la publicité ciblée ni au crédit ;
- aucun humain ne les lit, le développeur n'y ayant pas accès.

## Ce que nous ne faisons pas

- Aucune publicité, aucun identifiant publicitaire.
- Aucun outil de statistiques ni de rapport de plantage tiers.
- Aucune vente ni aucun partage de données avec des tiers.

## Public

L'application s'adresse aux adultes (18 ans et plus).

## Contact

Pour toute question : **2ee3m3x0v@mozmail.com**.
