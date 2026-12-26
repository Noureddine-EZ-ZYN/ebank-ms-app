# E-Bank Microservices & Agent IA

**README — Guide de lancement, configuration, comptes de démonstration, captures d'écran et scénarios de test**

| Élément | Valeur |
|---|---|
| **Stack** | Spring Boot 4.1.1, Spring Cloud 2025.1.3, Spring AI 1.1.2, Angular 22+, Bootstrap 5.3, Keycloak 26, Kafka 3.9, MCP |
| **Architecture** | Microservices + Eureka + API Gateway + Agent Gemini |
| **Sécurité** | OAuth2 / OIDC, rôles `CLIENT`, `CONSEILLER`, `BOT` |
| **Observabilité** | `X-Trace-Id`, W3C `traceparent`, MDC, réponses 503 |
| **Dépôt** | `ebank-ms-app` |

**Documentation associée :** [`SECURITY.md`](SECURITY.md) (sécurité, droits, dépannage), [`OBSERVABILITY.md`](OBSERVABILITY.md) (traçabilité de bout en bout et panne simulée), [`docker-compose.yml`](docker-compose.yml) (Kafka + Keycloak), [`keycloak/ebank-realm.json`](keycloak/ebank-realm.json) (realm importé), ainsi que la version LaTeX de ce document : [`README.tex`](README.tex) / [`README.pdf`](README.pdf).

---

## Sommaire

1. [Présentation de l'application](#1-présentation-de-lapplication)
2. [Prérequis](#2-prérequis)
3. [Configuration](#3-configuration)
4. [Comptes de démonstration](#4-comptes-de-démonstration)
5. [Captures d'écran de l'application](#5-captures-décran-de-lapplication)
6. [Scénarios de test](#6-scénarios-de-test)

---

## 1. Présentation de l'application

**ebank-ms-app** est une application bancaire distribuée composée de microservices Spring Cloud et d'un agent conversationnel basé sur Spring AI, Google Gemini et le protocole MCP (*Model Context Protocol*). Elle permet de gérer les clients, les comptes bancaires (courants et épargne), les demandes de crédit (dépôt, consultation, acceptation, refus) et les notifications, avec un assistant virtuel accessible depuis Angular et Telegram.

### Composants et ports

| Composant | Port | Technologies | Rôle |
|---|---:|---|---|
| `discovery-service` | 8761 | Eureka Server | Annuaire de découverte des microservices |
| `gateway-service` | 9999 | Spring Cloud Gateway (WebFlux), Resource Server JWT, CORS | Point d'entrée unique, routage Eureka, validation JWT, filtre de trace |
| `customer-service` | 8056 | Spring Boot, JPA, H2, MCP Server | Gestion des clients et liaisons Telegram, outils MCP |
| `ebank-service` | 8057 | Spring Boot, JPA, H2, Feign, MCP Server | Gestion des comptes bancaires, clients des comptes réservés au conseiller |
| `credit-service` | 8059 | Spring Boot, JPA, H2, Kafka Producer, MCP Server | Demandes de crédit et décisions, publication des événements Kafka |
| `notification-service` | 8061 | Spring Boot, JPA, H2, Kafka Consumer | Notifications des nouvelles demandes (conseiller) et décisions (client) |
| `ebank-bot` | 8060 | Spring AI, Gemini, MCP Client, Telegram | Agent conversationnel, appels MCP authentifiés en rôle `BOT` |
| `angular-front` | 4200 | Angular 22+, Bootstrap 5.3, keycloak-js | Interface web : crédits, comptes, clients, conseiller, notifications, Telegram, bot |
| `keycloak` | 8180 | Keycloak 26.0.0 | Émission des jetons, realm `ebank`, rôles et comptes |
| `kafka` | 9092 | Apache Kafka 3.9.0 (KRaft) | Bus d'événements crédit vers notifications |

---

## 2. Prérequis

- **Docker Desktop** en cours d'exécution (conteneurs Kafka et Keycloak).
- **JDK 17** pour `credit-service`, `gateway-service` et `notification-service`.
- **JDK 21 ou supérieur** pour `customer-service`, `ebank-service` et `ebank-bot` (compilation en `release 21`).
- **Node.js et npm** pour le frontend Angular.
- **PowerShell** pour les scripts de démonstration (`scripts/*.ps1`).
- Un accès Internet pour Google Gemini (clé API `GEMINI_API_KEY`) et Telegram (`TELEGRAM_TOKEN`).
- Facultatif : MiKTeX/TeX Live pour recompiler `README.tex`.

---

## 3. Configuration

### 3.1 Docker Compose : Kafka et Keycloak

Le fichier `docker-compose.yml` démarre deux conteneurs : Kafka en mode KRaft et Keycloak avec import automatique du realm `keycloak/ebank-realm.json`.

```powershell
docker compose up -d
docker compose ps
```

- Keycloak : `http://localhost:8180` — realm `ebank`, console d'administration `admin / admin`.
- Kafka : `localhost:9092`.

### 3.2 Configuration Kafka

#### Service Kafka

| Paramètre | Valeur / rôle |
|---|---|
| Image | `apache/kafka:3.9.0` (conteneur `ebank-kafka`) |
| Port | `9092:9092` (listener `PLAINTEXT`) |
| Mode | KRaft (pas de ZooKeeper) : `KAFKA_PROCESS_ROLES=broker,controller` |
| Node ID | `KAFKA_NODE_ID=1` |
| Listeners | `PLAINTEXT://:9092` et `CONTROLLER://:9093` |
| Advertised listener | `PLAINTEXT://localhost:9092` |
| Contrôleur | listener `CONTROLLER`, quorum `1@localhost:9093` |
| Réplication | facteurs `1` pour offsets, transactions et min ISR |
| Partitions par défaut | `KAFKA_NUM_PARTITIONS=3`, délai de rééquilibrage initial `0` |

#### Topics

Les topics sont déclarés par `KafkaTopicConfig` dans `credit-service` avec **3 partitions** et **1 réplica**.

| Topic | Partitions | Réplicas | Producteur / événement | Consommateur / effet |
|---|---:|---:|---|---|
| `credit-created-events` | 3 | 1 | `credit-service`, `CreditEvent.created` lors de `POST /credits` | `notification-service` : notification « Nouvelle demande de crédit » (audience `CONSEILLER`) |
| `credit-decision-events` | 3 | 1 | `credit-service`, `CreditEvent.decided` lors d'acceptation ou de refus | `notification-service` : notification « Demande de crédit acceptée / refusée » (audience `CLIENT`) |

#### Producteur et consommateur

```properties
# credit-service (producteur)
spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.acks=all
spring.kafka.producer.retries=3
spring.kafka.producer.properties.max.block.ms=3000
ebank.kafka.topics.credit-created=credit-created-events
ebank.kafka.topics.credit-decision=credit-decision-events

# notification-service (consommateur)
spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
spring.kafka.consumer.group-id=notification-service-group
spring.kafka.consumer.auto-offset-reset=earliest
spring.kafka.consumer.key-deserializer=org.apache.kafka.common.serialization.StringDeserializer
spring.kafka.consumer.value-deserializer=org.apache.kafka.common.serialization.StringDeserializer
ebank.kafka.topics.credit-created=credit-created-events
ebank.kafka.topics.credit-decision=credit-decision-events
```

### 3.3 Keycloak, OIDC et rôles

| Client | Type | Usage |
|---|---|---|
| `ebank-front` | Public (PKCE S256), direct access grants activés pour les tests | Connexion de l'interface Angular et obtention de jetons de démonstration |
| `ebank-bot` | Confidentiel, service accounts activés, secret de dev `ebank-bot-secret` | Jeton technique de rôle `BOT` pour les serveurs MCP et la vérification Telegram |

### 3.4 Bases H2 en mémoire

Chaque service métier utilise une base H2 en mémoire dédiée : `customer-db`, `accounts-db`, `credit-db`, `notification-db`.
Les URL contiennent `DB_CLOSE_DELAY=-1` afin que la base ne soit pas supprimée lorsque HikariCP recycle toutes ses connexions après une longue durée de vie du processus. Les données sont réinitialisées à chaque redémarrage du service (jeu de données de démonstration).

---

## 4. Comptes de démonstration

Realm : `ebank`. Console d'administration : `http://localhost:8180` (`admin / admin`).

| Utilisateur | Mot de passe | Rôle | `customer_id` | Usage |
|---|---|---|---:|---|
| `mohammed` | `client123` | `CLIENT` | 1 | Déposer ses crédits, voir sa fiche et ses notifications, lier Telegram, utiliser le bot |
| `imane` | `client123` | `CLIENT` | 2 | Vérifier l'isolation des données entre clients |
| `yassine` | `client123` | `CLIENT` | 3 | Idem |
| `conseiller` | `conseiller123` | `CONSEILLER` | --- | Lister clients et comptes, traiter les crédits, dashboard, notifications des nouvelles demandes |
| `service-account-ebank-bot` | *client credentials* | `BOT` | --- | Compte technique du bot (client `ebank-bot`, secret `ebank-bot-secret`) |

### Règles d'accès principales

- **CLIENT** : accède à `/credits` (ses propres demandes), `/notifications` (décisions le concernant, audience `CLIENT`), `/telegram` et `/bot`. L'accès à `/accounts`, `/customers` et `/advisor` lui est refusé (redirection Angular et `403` côté API).
- **CONSEILLER** : accède à `/accounts`, `/customers`, `/advisor` et aux notifications des nouvelles demandes (audience `CONSEILLER`). Il ne peut pas déposer de demande de crédit (`403` sur `POST /credits`).
- **BOT** : seul rôle autorisé sur les endpoints `/mcp` des serveurs MCP et sur les endpoints internes Telegram de `customer-service`. Il ne peut pas appeler `/chat`, `/telegram/**` ni `/EBANK-BOT/**`.
- Les guards Angular ne sont qu'un confort : les rôles et la propriété des données sont vérifiés côté serveur (gateway et chaque microservice).

---

## 5. Captures d'écran de l'application

Cette section regroupe les captures des interfaces principales. Les captures des scénarios de test (chatbot, Telegram, notifications, observabilité) se trouvent dans la section [Scénarios de test](#6-scénarios-de-test).

### 5.1 Authentification Keycloak et console d'administration

<img src="images-readme/kecloak_login.png" alt="Page de connexion Keycloak du realm ebank" width="100%">

*Figure 1 — Page de connexion Keycloak du realm `ebank` (exemple avec `mohammed`).*

<img src="images-readme/kecloak_interface.png" alt="Console d'administration Keycloak" width="100%">

*Figure 2 — Console d'administration Keycloak : clients du realm `ebank`, dont `ebank-front` et `ebank-bot`.*

### 5.2 Interface conseiller : comptes et clients

<img src="images-readme/consiellier_login.png" alt="Connexion Keycloak avec le compte conseiller" width="100%">

*Figure 3 — Connexion Keycloak avec le compte `conseiller` (rôle `CONSEILLER`).*

<img src="images-readme/liste%20des%20comptes_interface.png" alt="Page accounts du conseiller" width="100%">

*Figure 4 — Page `/accounts` du conseiller : liste des comptes bancaires, formulaire de création et validation du solde initial.*

<img src="images-readme/clients_interface.png" alt="Page customers du conseiller" width="100%">

*Figure 5 — Page `/customers` du conseiller : liste des clients et ajout d'un nouveau client.*

### 5.3 Interface client : demande de crédit

<img src="images-readme/credit_interface.png" alt="Page credits du client" width="100%">

*Figure 6 — Page `/credits` du client `mohammed` : dépôt d'une demande et liste de ses demandes avec leur statut.*

### 5.4 Liaison Telegram

<img src="images-readme/telegramm_interface1.png" alt="Page telegram : génération du code de liaison" width="100%">

*Figure 7 — Page `/telegram` : génération d'un code de liaison temporaire à envoyer au chatbot Telegram.*

<img src="images-readme/telegramm_interface2.png" alt="Page telegram : compte associé" width="100%">

*Figure 8 — Page `/telegram` : compte Telegram associé à l'identité E-Bank du client.*

<p align="center">
<img src="images-readme/telegramm_interface_connection.png.jpeg" alt="Conversation Telegram avec le bot EbankBot67" width="340">
</p>

*Figure 9 — Conversation Telegram avec le bot `EbankBot67` : envoi de la commande `/link EBK-...` et confirmation de l'association au client `Mohammed`.*

---

## 6. Scénarios de test

### 6.1 Scénario 1 — Demande de crédit via le chatbot Angular

1. Avec `mohammed`, ouvrir `/bot` et envoyer :

   > *« Je suis mohammed. Je veux déposer une demande de crédit de 1000 MAD sur 5 mois avec type de crédit PERSONAL. »*

2. Répondre `oui` : le bot renvoie la référence et le statut `PENDING`.
3. Vérifier la notification de nouvelle demande côté conseiller, accepter dans `/advisor`, puis vérifier la notification d'acceptation côté client.

<img src="images-readme/test%20credit%20depuis%20bot.png" alt="Chatbot Angular : récapitulatif" width="100%">

*Figure 10 — Chatbot : récapitulatif avant confirmation.*

<img src="images-readme/test%20credit%20depuis%20bot2.png" alt="Chatbot Angular : demande enregistrée" width="100%">

*Figure 11 — Chatbot : demande enregistrée (`PENDING`).*

<img src="images-readme/test%20credit%20depuis%20bot._notification_consieller.png" alt="Notification conseiller : nouvelle demande" width="100%">

*Figure 12 — Notification conseiller : nouvelle demande de crédit.*

<img src="images-readme/test%20credit%20depuis%20bot._accepter_credit_consieller.png" alt="Acceptation par le conseiller" width="100%">

*Figure 13 — Tableau de bord conseiller : acceptation de la demande.*

<img src="images-readme/test%20credit%20depuis%20bot._notification_client.png" alt="Notification client : demande acceptée" width="100%">

*Figure 14 — Notification client : demande acceptée.*

### 6.2 Scénario 2 — Liaison Telegram et demande de crédit via Telegram

1. Avec `mohammed`, ouvrir `/telegram` et générer `/link EBK-XXXXXX`.
2. Dans Telegram, envoyer cette commande au bot `EbankBot67`, puis la demande :

   > *« Je suis le mohammed. Je veux déposer une demande de crédit de 5000 MAD sur 2 mois avec type de credit est PERSONAL. »*

3. Répondre `Oui` : le bot renvoie la référence et le statut `PENDING`.
4. Vérifier la notification conseiller, accepter dans `/advisor`, puis contrôler la notification client et le statut dans Telegram (`Verifier le status de mon credit`).

<p align="center">
<img src="images-readme/test%20credit%20depuis%20telegramm.png.jpeg" alt="Telegram : dépôt d'une demande de crédit" width="340">
</p>

*Figure 15 — Telegram : dépôt et confirmation de la demande.*

<img src="images-readme/test%20credit%20depuis%20telegramm_notification_consieller.jpeg.png" alt="Notification conseiller : nouvelle demande Telegram" width="100%">

*Figure 16 — Notification conseiller : nouvelle demande via Telegram.*

<img src="images-readme/test%20credit%20depuis%20telegramm._accepter_credit_consieller.png" alt="Acceptation de la demande Telegram par le conseiller" width="100%">

*Figure 17 — Tableau de bord conseiller : acceptation de la demande.*

<img src="images-readme/test%20credit%20depuis%20telegramm._notification_client.png" alt="Notification client : demande acceptée" width="100%">

*Figure 18 — Notification client : demande acceptée.*

<p align="center">
<img src="images-readme/test%20credit%20depuis%20telegramm._verfier_statu.png.jpeg" alt="Telegram : vérification du statut" width="340">
</p>

*Figure 19 — Telegram : vérification du statut (`ACCEPTED`).*

### 6.3 Scénario 3 — Observabilité et simulation d'indisponibilité

`X-Trace-Id` + `traceparent` : `Angular → gateway-service → ebank-bot → MCP → credit-service`.
En panne, le bot renvoie `503` avec un message clair et la référence technique.

#### Test nominal

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1
```

Depuis IntelliJ, utiliser `-SkipLogCheck` puis rechercher le `traceId` dans les consoles Run.

<img src="images-readme/test_observibilite.png" alt="Scénario nominal d'observabilité" width="100%">

*Figure 20 — Scénario nominal : HTTP 200 et `X-Trace-Id` récupéré.*

<img src="images-readme/test_observibilite2.png" alt="Logs non redirigés" width="100%">

*Figure 21 — Logs dans IntelliJ : `-SkipLogCheck`, corrélation manuelle dans les consoles.*

#### Panne de `credit-service`

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1 -SimulateOutage
```

<img src="images-readme/test_observibilite3.png" alt="Scénario de panne credit-service" width="100%">

*Figure 22 — Panne : `credit-service` `DOWN`, réponse HTTP 503 avec `X-Trace-Id`.*

<img src="images-readme/test_observibilite4.png" alt="Localisation de la panne et redémarrage" width="100%">

*Figure 23 — Localisation de la panne et redémarrage de `credit-service`.*

Réponse pendant la panne :

```http
HTTP/1.1 503 Service Unavailable
Content-Type: text/plain;charset=UTF-8
X-Trace-Id: <traceId>
Retry-After: 30

Le service de credit est momentanement indisponible. Votre demande n'a pas ete enregistree.
Merci de reessayer dans quelques instants. Reference technique : <traceId>
```

- Gateway et bot : `UP`. `credit-service` : `DOWN` ou connexion refusée.
- `traceId` présent dans la gateway et le bot, absent de `credit-service`.
- Reprise : relancer `credit-service` ; si `MCP session with server terminated`, réessayer après quelques secondes.
- Après `-SimulateOutage`, libérer le port `8059` avant de relancer `credit-service` depuis IntelliJ.
