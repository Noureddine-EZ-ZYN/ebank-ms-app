# E-Bank Microservices & AI Agent Application (`ebank-ms-app`)

[![Java](https://img.shields.io/badge/Java-21%2B-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?style=for-the-badge&logo=spring-boot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Cloud](https://img.shields.io/badge/Spring_Cloud-2025.1.3-6DB33F?style=for-the-badge&logo=spring&logoColor=white)](https://spring.io/projects/spring-cloud)
[![Spring AI](https://img.shields.io/badge/Spring_AI-1.1.2-green?style=for-the-badge&logo=spring&logoColor=white)](https://spring.io/projects/spring-ai)
[![Google Gemini](https://img.shields.io/badge/Google_Gemini-GenAI-4285F4?style=for-the-badge&logo=google&logoColor=white)](https://aistudio.google.com/)
[![MCP](https://img.shields.io/badge/MCP-Model_Context_Protocol-purple?style=for-the-badge)](https://modelcontextprotocol.io/)
[![Angular](https://img.shields.io/badge/Angular-22%2B-DD0031?style=for-the-badge&logo=angular&logoColor=white)](https://angular.dev/)
[![Bootstrap](https://img.shields.io/badge/Bootstrap-5.3-7952B3?style=for-the-badge&logo=bootstrap&logoColor=white)](https://getbootstrap.com/)

---

## Présentation du Projet

**ebank-ms-app** est une application bancaire distribuée basée sur une architecture de **microservices** moderne avec **Spring Cloud**, couplée à un **Agent Intelligent conversationnel** propulsé par **Spring AI**, **Google Gemini** et le protocole standard **MCP (Model Context Protocol)**. 

Le système permet la gestion des clients, des comptes bancaires (comptes courants et comptes d'épargne) et des demandes de crédit (création, consultation, acceptation et refus), et offre aux utilisateurs un assistant virtuel capable d'interagir directement avec les microservices métier pour exécuter des requêtes en langage naturel (recherche de comptes, consultation de soldes, etc.).

---

##  Architecture Globale & Structure du Projet

L'application est découpée en plusieurs microservices autonomes orchestrés via un annuaire Eureka et exposés au travers d'une API Gateway unique :

![Structure du Projet](images-readme/project-structure.png)


##  Composants du Système

### 1. `discovery-service` (Port: `8761`)
* **Technologie :** Spring Cloud Netflix Eureka Server.
* **Rôle :** Serveur d'enregistrement et de découverte dynamique pour l'ensemble des microservices de l'écosystème.

### 2. `gateway-service` (Port: `9999`)
* **Technologie :** Spring Cloud Gateway (WebFlux réactif).
* **Rôle :** Point d'entrée unique de l'architecture.
* **Fonctionnalités :** 
  * Résolution et routage dynamique des services via Eureka (`DiscoveryClientRouteDefinitionLocator`).
  * Route explicite `/credits/**` vers `credit-service` (`lb://CREDIT-SERVICE`).
  * Configuration globale CORS autorisant les requêtes du frontend Angular.

### 3. `customer-service` (Port: `8056`)
* **Technologie :** Spring Boot, Spring Data JPA, H2 Database, Spring AI MCP Server (`spring-ai-starter-mcp-server-webmvc`).
* **Rôle :** Gestion des clients de la banque (id, nom, email).
* **Outils MCP exposés (`@McpTool`) :**
  * `Get All customers` : Récupération de tous les clients.
  * `Find a customer by id` : Recherche d'un client par son identifiant.
  * `Save a new customer` : Enregistrement d'un nouveau client.

### 4. `ebank-service` (Port: `8057`)
* **Technologie :** Spring Boot, Spring Data JPA, H2 Database, Spring Cloud OpenFeign, Spring AI MCP Server.
* **Rôle :** Gestion des comptes bancaires (Courant `CURRENT-ACCOUNT`, Épargne `SAVING-ACCOUNT`).
* **Intégration :** Communication inter-services avec `customer-service` via OpenFeign (`CustomerRestClient`).
* **Outils MCP exposés (`@McpTool`) :**
  * `Get all bank accounts` : Liste de tous les comptes bancaires.
  * `Get a bank account by id` : Détails d'un compte spécifique.
  * `Save a new bank account` : Création d'un nouveau compte bancaire.

### 5. `credit-service` (Port: `8059`)
* **Technologie :** Spring Boot, Spring Data JPA, H2 Database (base dédiée `credit-db`), Bean Validation, Spring Cloud Netflix Eureka Client.
* **Rôle :** Gestion du cycle de vie des demandes de crédit via l'entité `CreditRequest` (client, montant, durée, type, statut, date de décision, commentaire).
* **Statuts :** `PENDING` → `ACCEPTED` ou `REJECTED`. Une demande déjà traitée ne peut plus être acceptée ou refusée (HTTP `409`).
* **API REST exposées :**
  * `POST /credits` : Création d'une demande de crédit (statut initial `PENDING`).
  * `GET /credits` : Consultation de toutes les demandes (filtre optionnel `?status=PENDING|ACCEPTED|REJECTED`).
  * `GET /credits/{id}` : Consultation d'une demande par son identifiant.
  * `GET /credits/customer/{customerId}` : Demandes d'un client.
  * `PUT /credits/{id}/accept` : Acceptation d'une demande (commentaire optionnel).
  * `PUT /credits/{id}/reject` : Refus d'une demande (commentaire optionnel).
* **Accès :** Directement sur le port `8059`, via Eureka (`/CREDIT-SERVICE/**`) ou via la Gateway (`http://localhost:9999/credits/**`).

### 6. `ebank-bot` (Port: `8058`)
* **Technologie :** Spring AI, Google GenAI (`gemini-3.8-flash`), MCP Client (`spring-ai-starter-mcp-client`), ChatMemory Advisor.
* **Rôle :** Agent conversationnel intelligent.
* **Fonctionnalités :**
  * Connexion MCP en temps réel via Streamable HTTP (`/mcp`) vers `customer-service` et `ebank-service`.
  * Mémoire contextuelle des conversations (`MessageChatMemoryAdvisor`).
  * Endpoints REST `/chat` et intégrations prêtes pour **Telegram** et **Discord**.

### 7. `angular-front` (Port: `4200`)
* **Technologie :** Angular 22+, Bootstrap 5, Bootstrap Icons, `ngx-markdown`.
* **Fonctionnalités :**
  * Dashboard de consultation des comptes avec gestion réactive des états (Loading, Success, Error).
  * Interface de chat avec le Bot AI (interrogation en langage naturel et rendu Markdown).
  * Intercepteur HTTP centralisé pour la gestion dynamique du loader.

---

## Aperçu de l'Interface Utilisateur

### Consultation des comptes bancaires
Affichage dynamique de la liste des comptes avec leur solde, type et client associé :

![Consultation des Comptes](images-readme/accounts.png)

---

## Sécurité (Keycloak, OAuth2 / OIDC et rôles)

L'application est protégée par **Keycloak** (realm `ebank`, port `8180`) :

- **Angular** : authentification OIDC Authorization Code + PKCE (`keycloak-js`), interceptor qui ajoute le JWT `Bearer`, guards de routes par rôle.
- **Gateway** : validation des JWT (JWKS Keycloak), CORS limité à `http://localhost:4200` / `http://127.0.0.1:4200`, route `/EBANK-BOT/**` réservée aux rôles `CLIENT`/`CONSEILLER`.
- **Microservices** (`credit-service`, `customer-service`, `notification-service`, `ebank-service`, `ebank-bot`) : resource servers OAuth2 avec règles de propriété et de rôles vérifiées côté serveur.
- **Rôles** : `CLIENT` (ses propres demandes de crédit, sa fiche, ses notifications de décision, son compte Telegram), `CONSEILLER` (liste des comptes et des clients, traitement des crédits, dashboard, notifications de nouvelle demande) et `BOT` (compte technique `ebank-bot` pour les serveurs MCP et la vérification Telegram).

Kit de démarrage et de démonstration :

| Élément | Fichier |
|---|---|
| Guide complet (lancement, comptes de démo, matrice des droits, dépannage) | [`SECURITY.md`](SECURITY.md) |
| Infra Docker (Keycloak + Kafka) et realm importé | [`docker-compose.yml`](docker-compose.yml), [`keycloak/ebank-realm.json`](keycloak/ebank-realm.json) |
| Script de démonstration API (jetons CLIENT / CONSEILLER / BOT, contrôles 401/403/200) | [`scripts/demo-security.ps1`](scripts/demo-security.ps1) |
| Guide d'observabilité (traçabilité de bout en bout, panne simulée de `credit-service`) | [`OBSERVABILITY.md`](OBSERVABILITY.md) |
| Script de démonstration observabilité (suivi du dépôt, panne simulée 503, corrélation logs) | [`scripts/demo-observability.ps1`](scripts/demo-observability.ps1) |

Démarrage rapide :

```powershell
docker compose up -d
.\mvnw.cmd -f discovery-service\pom.xml spring-boot:run   # puis les autres services (voir SECURITY.md)
cd angular-front; npm install; npm start                  # http://localhost:4200
```

Tests automatisés (sans Docker) : voir la section 8 de [`SECURITY.md`](SECURITY.md).

---

## Observabilité (traçabilité et pannes)

Le projet propage un identifiant de trace (`X-Trace-Id` + W3C `traceparent`) depuis le chatbot
Angular (ou tout client HTTP) à travers la gateway et `ebank-bot` jusqu'à `credit-service` via
les appels MCP. Les logs des trois services partagent le même `traceId` (MDC). En cas
d'indisponibilité de `credit-service`, le chatbot répond `503` avec un message clair pour le
client et une référence technique corrélable dans les logs.

| Élément | Fichier |
|---|---|
| Guide complet (chaîne de trace, logs, panne simulée, dépannage) | [`OBSERVABILITY.md`](OBSERVABILITY.md) |
| Script de démonstration (suivi d'un dépôt, simulation de panne, localisation) | [`scripts/demo-observability.ps1`](scripts/demo-observability.ps1) |

