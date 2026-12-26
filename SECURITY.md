# Sécurité E-Bank — Keycloak, OAuth2 / OIDC et droits par rôle

Ce document décrit la sécurisation mise en place dans `ebank-ms-app`, comment la lancer, la tester et la démontrer.

---

## 1. Vue d'ensemble

```
Angular (localhost:4200)
   │  1. OIDC Authorization Code + PKCE S256 (keycloak-js)
   ▼
Keycloak (localhost:8180, realm "ebank")
   │  2. JWT d'accès (RS256) avec realm_access.roles + claim customer_id
   ▼
Angular ──Authorization: Bearer <JWT>──► gateway-service (9999)
                                             │  valide la signature (JWKS Keycloak)
                                             │  CORS limité à localhost:4200 / 127.0.0.1:4200
                                             ▼
                     credit-service / customer-service / notification-service
                     ebank-service / ebank-bot  (resource servers OAuth2)
                                             ▲
ebank-bot (client confidentiel "ebank-bot")   │
   │  3. grant client_credentials ──► Keycloak
   │  4. JWT technique rôle BOT ────► serveurs MCP (/mcp) + endpoints internes Telegram
   └───────────────────────────────────────────┘
```

Principes retenus :

- **Authentification centralisée** dans Keycloak (realm `ebank`, clé `CLIENT` + `CONSEILLER` + `BOT`).
- **Le frontend n'a aucun secret** : client public `ebank-front` avec PKCE S256.
- **Les rôles et l'identité client sont vérifiés côté serveur** (Gateway + chaque microservice).
  Les guards Angular ne sont qu'un confort d'interface.
- **Le chatbot possède son propre compte technique** (client confidentiel, grant `client_credentials`)
  avec le seul rôle `BOT`, qui ne peut ni se connecter au frontend ni appeler les API utilisateur.
- **Les jetons sont validés localement** par chaque resource server via l'URI d'émetteur Keycloak
  (`spring.security.oauth2.resourceserver.jwt.issuer-uri`), sans appel bloquant par requête.

---

## 2. Composants et ports

| Composant | Port | Rôle sécurité |
|---|---:|---|
| `keycloak` (Docker) | `8180` | Émission des jetons, realm `ebank` importé au démarrage |
| `kafka` (Docker) | `9092` | Événements crédit → notifications |
| `discovery-service` | `8761` | Annuaire Eureka (non sécurisé, usage interne) |
| `gateway-service` | `9999` | Resource server réactif, validation JWT, CORS, règle `/EBANK-BOT/**` |
| `customer-service` | `8056` | Resource server, propriété clients et liaisons Telegram, serveur MCP |
| `ebank-service` | `8057` | Resource server, serveur MCP, comptes réservés au `CONSEILLER`, propagation du Bearer via Feign |
| `credit-service` | `8059` | Resource server, règles de propriété et de traitement des crédits, serveur MCP |
| `ebank-bot` | `8060` | Client technique Keycloak sortant, resource server entrant, client MCP |
| `notification-service` | `8061` | Resource server, propriété des notifications |
| `angular-front` | `4200` | Client OIDC public, interceptor Bearer, guards de routes |

---

## 3. Comptes de démonstration

Realm : `ebank` — Console admin : `http://localhost:8180` (`admin` / `admin`).

| Utilisateur | Mot de passe | Rôle realm | `customer_id` | Usage |
|---|---|---|---|---|
| `mohammed` | `client123` | `CLIENT` | `1` | Déposer/lire ses crédits, sa fiche, ses notifications, lier Telegram, discuter avec le bot |
| `imane` | `client123` | `CLIENT` | `2` | Vérifier qu'un client ne voit pas les données de `mohammed` |
| `yassine` | `client123` | `CLIENT` | `3` | Idem |
| `conseiller` | `conseiller123` | `CONSEILLER` | *(aucun)* | Lister les clients, consulter/traiter toutes les demandes, dashboard, notifications |
| `service-account-ebank-bot` | *(client credentials)* | `BOT` | *(aucun)* | Compte technique du bot (client `ebank-bot`, secret `ebank-bot-secret` en dev) |

Le claim `customer_id` est produit par un mapper d'attribut utilisateur (`customerId` → `customer_id`)
défini sur le client `ebank-front`.

---

## 4. Matrice des autorisations

Légende : `—` = refusé (`401` sans jeton valide, `403` si rôle insuffisant), `✅` = autorisé,
`propre` = uniquement les données du `customer_id` du jeton.

### Gateway (`gateway-service`)

| Route | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `/actuator/health`, `/actuator/info` | ✅ | ✅ | ✅ | ✅ |
| `OPTIONS /**` (préflight CORS) | ✅ (origine autorisée uniquement) | ✅ | ✅ | ✅ |
| `/EBANK-BOT/**` | — | ✅ | ✅ | — |
| Toute autre route | — | ✅ | ✅ | ✅ (rôles vérifiés par le service cible) |

Origines CORS autorisées : `http://localhost:4200` et `http://127.0.0.1:4200` uniquement.

### `credit-service`

| Endpoint | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `POST /credits` | — | ✅ pour `customer_id` (403 si autre client) | — | — |
| `GET /credits` | — | — | ✅ | — |
| `GET /credits/{id}` | — | propre | ✅ | — |
| `GET /credits/customer/{customerId}` | — | propre | ✅ | — |
| `PUT /credits/{id}/accept` / `reject` | — | — | ✅ | — |
| `/mcp`, `/mcp/**` | — | — | — | ✅ |

### `customer-service`

| Endpoint | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `GET /customers` | — | — | ✅ | — |
| `POST /customer` | — | — | ✅ | — |
| `GET /customers/{id}` | — | propre | ✅ | ✅ (lecture pour MCP) |
| `GET /telegram-links/customer/{customerId}` | — | propre | ✅ | — |
| `DELETE /telegram-links/customer/{customerId}` | — | propre | ✅ | — |
| `POST /telegram-links/code` | — | propre | — | — |
| `POST /telegram-links/direct` | — | propre | — | — |
| `POST /telegram-links/verify` | — | — | — | ✅ |
| `GET` / `DELETE /telegram-links/by-chat/{chatId}` | — | — | — | ✅ |
| `/mcp`, `/mcp/**` | — | — | — | ✅ |

### `notification-service`

| Endpoint | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `GET /notifications` (toutes / `?customerId=`) | — | — | ✅ (nouvelles demandes, audience `CONSEILLER`) | — |
| `GET /notifications/customer/{customerId}` | — | propre (décisions acceptées/refusées, audience `CLIENT`) | ✅ (nouvelles demandes du client, audience `CONSEILLER`) | — |
| `GET /notifications/customer/{customerId}/unread-count` | — | propre (audience `CLIENT`) | ✅ (audience `CONSEILLER`) | — |
| `PUT /notifications/{id}/read` | — | propre et audience `CLIENT` | ✅ et audience `CONSEILLER` | — |
| `PUT /notifications/customer/{customerId}/read-all` | — | propre (audience `CLIENT`) | ✅ (audience `CONSEILLER`) | — |
| `PUT /notifications/read-all` | — | — | ✅ (toutes les nouvelles demandes) | — |

### `ebank-service`

| Endpoint | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `GET /accounts`, `GET /accounts/{id}`, `POST /account` | — | — | ✅ | — |
| `/mcp`, `/mcp/**` | — | — | — | ✅ |

### `ebank-bot`

| Endpoint | Anonyme | CLIENT | CONSEILLER | BOT |
|---|---|---|---|---|
| `/chat`, `/telegram/**` | — | ✅ | ✅ | — |
| `/mcp`, `/mcp/**` | — | — | — | ✅ |
| `/actuator/health`, `/actuator/info` | ✅ | ✅ | ✅ | ✅ |

Lorsqu'un `CONSEILLER` crée un compte (`POST /account`), `ebank-service` appelle `customer-service`
via Feign en **propageant le jeton Bearer entrant** (`FeignAuthForwardingConfig`).
Les appels MCP émis par `ebank-bot` portent le jeton technique `BOT`
(`BotTokenProvider` + `McpSyncHttpClientRequestCustomizer`), et `CustomerLinkClient` l'utilise
pour les endpoints Telegram internes.

---

## 5. Lancement local

### Prérequis

- Docker Desktop (Kafka + Keycloak).
- JDK 17 pour `credit-service`, `gateway-service`, `notification-service`.
- **JDK 21 ou plus** pour `customer-service`, `ebank-service`, `ebank-bot` (propriété Maven `java.version=21`).
- Node.js / npm pour Angular.

### 1) Démarrer Kafka et Keycloak

```powershell
docker compose up -d
docker compose ps
```

Vérifier que Keycloak répond : `http://localhost:8180/realms/ebank/.well-known/openid-configuration`.

> **Important** : le realm n'est importé qu'à la création du conteneur Keycloak.
> Si vous aviez déjà lancé Keycloak avant l'ajout du rôle `BOT` et du client `ebank-bot`,
> recréez le conteneur pour réimporter `keycloak/ebank-realm.json` :
>
> ```powershell
> docker compose down
> docker compose up -d
> ```

### 2) Démarrer les services Spring

Ordre conseillé : `discovery-service`, puis `keycloak` déjà prêt, puis les autres services.

| Service | Commande (depuis la racine) |
|---|---|
| `discovery-service` | `.\mvnw.cmd -f discovery-service\pom.xml spring-boot:run` |
| `gateway-service` | `.\mvnw.cmd -f gateway-service\pom.xml spring-boot:run` |
| `customer-service` | `.\mvnw.cmd -f customer-service\pom.xml spring-boot:run` |
| `ebank-service` | `.\mvnw.cmd -f ebank-service\pom.xml spring-boot:run` |
| `credit-service` | `.\mvnw.cmd -f credit-service\pom.xml spring-boot:run` |
| `notification-service` | `.\mvnw.cmd -f notification-service\pom.xml spring-boot:run` |
| `ebank-bot` | `.\mvnw.cmd -f ebank-bot\pom.xml spring-boot:run` |

Variables d'environnement utiles :

| Variable | Défaut | Rôle |
|---|---|---|
| `KEYCLOAK_ISSUER_URI` | `http://localhost:8180/realms/ebank` | URI d'émetteur validée par tous les resource servers |
| `KEYCLOAK_TOKEN_URI` | `http://localhost:8180/realms/ebank/protocol/openid-connect/token` | Endpoint token utilisé par `ebank-bot` |
| `EBANK_BOT_CLIENT_ID` | `ebank-bot` | Client technique du bot |
| `EBANK_BOT_CLIENT_SECRET` | `ebank-bot-secret` (dev) | Secret du client `ebank-bot` |
| `GEMINI_API_KEY` | *(obligatoire pour démarrer `ebank-bot`)* | Clé Google GenAI |
| `TELEGRAM_TOKEN` | *(obligatoire pour démarrer `ebank-bot`)* | Jeton Telegram du bot |
| `CUSTOMER_SERVICE_URL` | `http://localhost:8056` | URL customer-service vue par `ebank-bot` |

Exemple PowerShell avant de lancer `ebank-bot` :

```powershell
$env:GEMINI_API_KEY = "votre-cle-gemini"
$env:TELEGRAM_TOKEN = "votre-token-telegram"
```

### 3) Démarrer Angular

```powershell
cd angular-front
npm install
npm start
```

Ouvrir `http://localhost:4200` : redirection automatique vers la page de connexion Keycloak.

---

## 6. Démonstration navigateur

1. **Connexion `mohammed` / `client123`** (`CLIENT`, `customer_id=1`).
   - La navbar n'affiche ni `Accounts`, ni `Clients`, ni `Conseiller`.
   - Aller manuellement sur `/accounts`, `/customers` ou `/advisor` redirige vers sa page d'accueil (`/credits`).
   - `Credits` : la page utilise le `customer_id` du jeton (pas de `GET /customers`) et permet de
     déposer une demande et de consulter uniquement ses propres demandes.
   - `Notifications` affiche uniquement les décisions (acceptée ou refusée) du conseiller sur
     ses propres demandes (jamais les notifications de création, réservées au conseiller).
   - `Telegram` et `Bot` sont accessibles.
   - Un appel direct à `GET /accounts` avec son jeton est refusé (`403`).
2. **Connexion `imane` / `client123`** (`CLIENT`, `customer_id=2`).
   - Ne voit aucune demande de crédit ni notification de `mohammed`.
3. **Connexion `conseiller` / `conseiller123`** (`CONSEILLER`).
   - Accès à `Accounts`, `Clients`, `Conseiller` (dashboard), à toutes les demandes et notifications.
   - `Notifications` affiche les notifications de **nouvelle demande de crédit** créée par les
     clients (audience `CONSEILLER`), pas les décisions destinées aux clients.
   - Ne peut pas déposer de demande de crédit (`POST /credits` renvoie `403`).
   - Peut accepter/refuser une demande ; la décision déclenche un événement Kafka consommé par
     `notification-service` : le client reçoit alors une notification d'acceptation ou de refus.
4. **Chatbot** : avec un utilisateur `CLIENT` ou `CONSEILLER`, le chat passe par la Gateway
   (`/EBANK-BOT/**`) puis `ebank-bot`. Celui-ci s'authentifie auprès de Keycloak avec son compte
   technique `BOT` pour appeler les serveurs MCP et vérifier les liaisons Telegram.

---

## 7. Démonstration automatisée (API)

Avec la stack démarrée, exécuter depuis la racine :

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo-security.ps1
```

Options disponibles : `-KeycloakUrl`, `-GatewayUrl`, `-CustomerServiceUrl`, `-EbankServiceUrl`,
`-CreditServiceUrl`, `-BotServiceUrl`, `-BotClientSecret`.

Le script :

1. obtient des jetons `CLIENT` (`mohammed`), `CONSEILLER` et `BOT` (`client_credentials`) auprès de Keycloak ;
2. vérifie l'authentification et les refus d'accès du gateway (le CORS est couvert par les tests automatisés du gateway) ;
3. vérifie les règles de crédit (création pour soi, refus pour autrui, acceptation par le conseiller) ;
4. vérifie que la liste des comptes bancaires est réservée au `CONSEILLER` (`403` pour un `CLIENT`) ;
5. vérifie la propriété des fiches clients et des notifications ;
6. vérifie que le jeton `BOT` est refusé sur `/chat`, `/telegram/**` et `/EBANK-BOT/**` ;
7. vérifie que seuls les jetons `BOT` accèdent aux endpoints `/mcp` des serveurs MCP ;
8. affiche un récapitulatif `OK` / `FAIL` et renvoie le code de sortie `1` en cas d'échec.

> Le script crée une demande de crédit puis l'accepte : cela alimente aussi l'événement Kafka
> de notification. Relancer les services réinitialise les bases H2 en mémoire.

Exemple manuel (PowerShell) pour tester un refus `403` :

```powershell
$token = (Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8180/realms/ebank/protocol/openid-connect/token" `
  -ContentType "application/x-www-form-urlencoded" `
  -Body "grant_type=password&client_id=ebank-front&username=mohammed&password=client123").access_token

Invoke-WebRequest -Uri "http://localhost:9999/credits/customer/2" -Headers @{ Authorization = "Bearer $token" }
# -> 403 Forbidden
```

---

## 8. Tests automatisés

| Module | Commande | Tests |
|---|---|---|
| `credit-service` | `.\mvnw.cmd -f credit-service\pom.xml test` | 14 tests (dont propriété, rôles crédits et observabilité) |
| `gateway-service` | `.\mvnw.cmd -f gateway-service\pom.xml test` | 12 tests (JWT, CORS, `/EBANK-BOT/**`, traçabilité `X-Trace-Id`) |
| `customer-service` | `.\mvnw.cmd -f customer-service\pom.xml test` | 10 tests (clients, Telegram, BOT, MCP) |
| `notification-service` | `.\mvnw.cmd -f notification-service\pom.xml test` | 7 tests (audience client/conseiller, idempotence, propriété) |
| `ebank-service` | `.\mvnw.cmd -f ebank-service\pom.xml test` | 8 tests (resource server, comptes réservés au conseiller, MCP, forward Feign) |
| `ebank-bot` | `.\mvnw.cmd -f ebank-bot\pom.xml test` | 16 tests (token BOT, sécurisation entrante, Bearer sortant, filtre de trace et réponse 503) |
| `angular-front` | `npx ng test --watch=false` (dans `angular-front`) | 30 tests (auth, guards, interceptor, pages, notifications client/conseiller) |

Notes :

- Les modules `customer-service`, `ebank-service` et `ebank-bot` compilent en `release 21` :
  définir `JAVA_HOME` vers un JDK 21+ si le JDK par défaut est 17.
  Exemple : `$env:JAVA_HOME = "C:\Users\<user>\.jdks\openjdk-26.0.2"`.
- Les tests utilisent des jetons simulés (`SecurityMockMvcRequestPostProcessors.jwt`,
  `SecurityMockServerConfigurers.mockJwt`) et un `JwtDecoder` de test : ils ne nécessitent
  ni Keycloak ni Kafka en marche.
- Les tests d'intégration `credit-service` et `notification-service` démarrent un Kafka embarqué
  (peuvent prendre ~1 minute).

---

## 9. Choix de sécurité et limites (contexte pédagogique)

- Le secret `ebank-bot-secret` et les comptes de démo sont **destinés au développement local**.
  En production : secrets fournis par variable d'environnement / coffre-fort, rotation, HTTPS
  obligatoire, `sslRequired` Keycloak, désactivation des grants `password` directs
  (`directAccessGrantsEnabled=false` sur `ebank-front` qui n'est utile qu'aux tests/curl), etc.
- `spring.jpa.hibernate.ddl-auto` / H2 en mémoire : base de démonstration, pas de persistance.
- L'authentification entre microservices réutilise le jeton de l'utilisateur (propagation du Bearer).
  Une architecture plus stricte pourrait utiliser des clients confidentiels par service ou un
  échange de jetons (`token-exchange`).
- `discovery-service` et les consoles H2 ne sont pas sécurisés : à restreindre sur un réseau non digne de confiance.
- Les tests vérifient les règles de rôles et de propriété au niveau HTTP, pas encore les scénarios
  navigateur de bout en bout avec un Keycloak réel (voir script de démo pour cela).

---

## 10. Dépannage

| Symptôme | Cause probable / solution |
|---|---|
| `401` sur toutes les API alors que le login Angular fonctionne | Keycloak pas prêt au démarrage du service ou `KEYCLOAK_ISSUER_URI` différent de l'émetteur du jeton (`localhost` vs `127.0.0.1`). Démarrer Keycloak d'abord, redémarrer les services. |
| Login Keycloak OK mais `403` partout | Rôles absents : realm importé avant l'ajout de `BOT`/rôles ou mauvais compte. Recréer le conteneur Keycloak (`docker compose down && docker compose up -d`). |
| `ebank-bot` ne démarre pas | `GEMINI_API_KEY` ou `TELEGRAM_TOKEN` manquant ; ou `EBANK_BOT_CLIENT_SECRET` incorrect. |
| Erreur de compilation `release version 21 not supported` | Utiliser un JDK 21+ (`JAVA_HOME`) pour `customer-service`, `ebank-service`, `ebank-bot`. |
| Le bot ne peut pas appeler les serveurs MCP (`401`/`403`) | Vérifier que `ebank-bot` obtient bien un jeton : `client_id=ebank-bot` et secret correspondent au realm ; le client doit avoir `serviceAccountsEnabled=true` et le compte technique le rôle `BOT`. |
| `403` sur `GET /customers` avec un compte `CLIENT` | Comportement attendu : la liste de tous les clients est réservée au `CONSEILLER`. |
| `403` sur `GET /accounts` ou `/accounts/{id}` avec un compte `CLIENT` | Comportement attendu : la liste et le détail des comptes (ainsi que leur création) sont réservés au `CONSEILLER`. Le `CLIENT` est redirigé vers `/credits` (sa page d'accueil) s'il tente d'ouvrir `/accounts`. |

---

## 11. Observabilité et corrélation des traces

Le suivi d'un dépôt de crédit depuis le chatbot jusqu'à `credit-service` est assuré par un
identifiant de trace (`X-Trace-Id`, complété par l'en-tête W3C `traceparent`) propagé par la
gateway, `ebank-bot` (y compris les appels MCP via `BotMcpClientConfig`) et `credit-service`.
Les logs des services portent `traceId=...` dans le MDC. En cas d'indisponibilité de
`credit-service`, `ebank-bot` répond `503` au client avec un message clair et la référence
technique, sans exposer l'erreur de transport.

| Élément | Fichier |
|---|---|
| Guide complet (chaîne de trace, logs, simulation de panne, localisation, dépannage) | [`OBSERVABILITY.md`](OBSERVABILITY.md) |
| Script de démonstration (dépôt suivi de bout en bout, panne simulée, corrélation des logs) | [`scripts/demo-observability.ps1`](scripts/demo-observability.ps1) |

Commandes :

```powershell
# Scenario nominal : suivi d'un depot de credit dans gateway, ebank-bot et credit-service
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1

# Scenario de panne : arret de credit-service, reponse 503, localisation, redemarrage
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1 -SimulateOutage
```

Tests ajoutés : `GatewayServiceApplicationTests` (génération/reprise de `X-Trace-Id`),
`ebank-bot` `ObservabilityTests` (filtre, customizer MCP, 503 et message client) et
`credit-service` `ObservabilityTests` (filtre de trace et MDC).
