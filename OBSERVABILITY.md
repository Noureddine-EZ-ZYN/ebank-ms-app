# Observabilité E-Bank — traçabilité de bout en bout et indisponibilité de `credit-service`

Ce document décrit le mécanisme de corrélation des traces mis en place pour suivre une demande
(un dépôt de crédit ou une simple consultation) depuis le chatbot jusqu'à `credit-service`,
simuler une indisponibilité de ce microservice, localiser la panne et vérifier le message
présenté au client.

Le mécanisme est **léger et sans dépendance externe** : il repose sur un identifiant de trace
(`X-Trace-Id`, 32 caractères hexadécimaux) et sur l'en-tête W3C `traceparent`, propagés de proche
en proche et journalisés dans le MDC de chaque service.

---

## 1. Principe et chaîne de trace

```
Angular (bot-ui) ou client HTTP
   │  GET /EBANK-BOT/chat?query=...&conversationId=...   Authorization: Bearer <JWT CLIENT/CONSEILLER>
   ▼
gateway-service :9999
   │  TraceIdWebFilter : lit X-Trace-Id ou traceparent, sinon génère un traceId
   │  propage X-Trace-Id + traceparent vers la route découverte via Eureka
   │  renvoie X-Trace-Id au client (y compris en erreur)
   ▼
ebank-bot :8060
   │  TraceIdFilter : place le traceId dans le MDC de la requête /chat
   │  EbankAIAgent : logs corrélés + appels outils MCP
   │  BotMcpClientConfig : ajoute Authorization Bearer BOT + X-Trace-Id + traceparent
   ▼  MCP Streamable HTTP (POST /mcp)
credit-service :8059
   │  TraceIdFilter : reprend X-Trace-Id/traceparent dans le MDC
   │  CreditService : logs "Credit request received" / "Credit request saved" / "Credit request processed"
   ▼
   H2 + Kafka (credit-created-events / credit-decision-events) + notifications
```

En cas d'indisponibilité de `credit-service`, l'appel MCP échoue avant tout traitement métier :
`ebank-bot` transforme l'échec de transport en `CreditServiceUnavailableException`, le contrôleur
répond **HTTP 503** avec un message clair et la référence de trace, puis le client (interface
Angular du bot) affiche ce message.

---

## 2. En-têtes et règles de corrélation

| En-tête | Sens | Format |
|---|---|---|
| `X-Trace-Id` | Identifiant de trace lisible, prioritaire s'il est valide | 32 hexadécimaux (min. ex. `0123456789abcdef0123456789abcdef`) |
| `traceparent` | Contexte W3C Trace Context | `00-<traceId 32 hex>-<spanId 16 hex>-01` |

Règles communes (`TraceContext` dans chaque service) :

1. Si `X-Trace-Id` est présent et valide (32 hexadécimaux, différent de tout à zéro), il est repris.
2. Sinon, si `traceparent` est valide, son `traceId` est repris.
3. Sinon, un nouveau `traceId` est généré (UUID sans tirets).
4. Le gateway positionne `X-Trace-Id` et `traceparent` sur la requête transmise et expose
   `X-Trace-Id` dans la réponse (y compris les réponses d'erreur et `/actuator/health`).
5. `ebank-bot` et `credit-service` placent le `traceId` dans le MDC (`traceId`) et le motif de log
   est `%5p [traceId=%X{traceId:-}]`.

Le CORS de la gateway autorise et expose `X-Trace-Id` pour les origines Angular
(`http://localhost:4200`, `http://127.0.0.1:4200`).

---

## 3. Fichiers et configuration

| Élément | Fichier | Rôle |
|---|---|---|
| Filtre global de trace | `gateway-service/.../observability/TraceIdWebFilter.java` | Génère/reprend et propage le traceId, journalise la requête |
| Contexte de trace gateway | `gateway-service/.../observability/TraceContext.java` | Validation/génération `X-Trace-Id` et `traceparent` |
| CORS gateway | `gateway-service/.../security/SecurityConfig.java` | Autorise `X-Trace-Id`, `traceparent` et expose `X-Trace-Id` |
| Filtre de trace bot | `ebank-bot/.../observability/TraceIdFilter.java` | MDC + réponse `X-Trace-Id` |
| Contexte de trace bot | `ebank-bot/.../observability/TraceContext.java` | Résolution, MDC, `runWithTrace` |
| Propagation MCP | `ebank-bot/.../security/BotMcpClientConfig.java` | Ajoute le Bearer BOT, `X-Trace-Id`, `traceparent` aux requêtes MCP |
| Agent et logs MCP | `ebank-bot/.../agents/EbankAIAgent.java` | Logs `MCP tool call ...` et mapping des erreurs de transport |
| Exception métier | `ebank-bot/.../exceptions/CreditServiceUnavailableException.java` | Message client + référence technique |
| Réponse HTTP 503 | `ebank-bot/.../controllers/EbankChatbotController.java` | Gestion `@ExceptionHandler`, en-tête `X-Trace-Id`, `Retry-After: 30` |
| Filtre de trace crédit | `credit-service/.../observability/TraceIdFilter.java` | MDC dans `credit-service` |
| Contexte de trace crédit | `credit-service/.../observability/TraceContext.java` | Résolution `X-Trace-Id` / `traceparent` |
| Logs métier crédit | `credit-service/.../service/CreditService.java` | Logs corrélés création / traitement |
| Config bot | `ebank-bot/src/main/resources/application.properties` | `spring.ai.tools.throw-exception-on-error=true`, motif de log, actuator |
| Config crédit | `credit-service/src/main/resources/application.properties` | Motif de log, actuator |

Propriétés ajoutées à `ebank-bot` :

```properties
spring.ai.tools.throw-exception-on-error=true
logging.pattern.level=%5p [traceId=%X{traceId:-}]
management.endpoints.web.exposure.include=health,info
```

`spring.ai.tools.throw-exception-on-error=true` est indispensable : sans cette option, Spring AI
renverrait le texte brut de l'erreur au modèle au lieu de laisser remonter l'échec MCP, et le
client ne recevrait pas le message 503 contrôlé.

`credit-service` :

```properties
logging.pattern.level=%5p [traceId=%X{traceId:-}]
management.endpoints.web.exposure.include=health,info
```

---

## 4. Logs à observer

| Service | Exemples de lignes (préfixées par `traceId=...`) | Interprétation |
|---|---|---|
| `gateway-service` | `Gateway request traceId=<id> method=GET path=/EBANK-BOT/chat` | La requête entre par la gateway et reçoit son traceId |
| `ebank-bot` | `Chatbot request started conversationId=...` | Début du traitement de la conversation |
| `ebank-bot` | `MCP tool call started tool=submitCreditRequest` | Appel de l'outil MCP de crédit |
| `ebank-bot` | `MCP tool call succeeded tool=submitCreditRequest` | L'outil a répondu (succès nominal) |
| `ebank-bot` | `MCP tool call failed tool=... cause=... creditServiceUnavailable=true` | Échec de transport vers `credit-service` |
| `ebank-bot` | `Credit service unavailable, returning friendly 503 to client traceId=<id>` | Le contrôleur transforme l'échec en 503 client |
| `credit-service` | `Credit request received customerId=1 amount=12000 durationMonths=24 type=PERSONAL channel=TELEGRAM` (ou `ANGULAR`) | La demande atteint le microservice |
| `credit-service` | `Credit request saved id=<uuid> customerId=1 status=PENDING` | La demande est enregistrée |
| `credit-service` | `Credit request processed id=<uuid> customerId=1 status=ACCEPTED` | Traitement d'une décision (accept/refus) |

Le même `traceId` doit se retrouver dans les logs de la gateway, du bot et de `credit-service`
pour un dépôt réussi. En cas de panne de `credit-service`, il se retrouve dans la gateway et le
bot, **mais pas** dans `credit-service`.

---

## 5. Indisponibilité de `credit-service` : message client et localisation

Lorsque `credit-service` est arrêté :

1. Le bot tente l'appel MCP vers `http://localhost:8059/mcp` (connexion refusée).
2. Le wrapper d'outil MCP détecte l'échec de transport et lève `CreditServiceUnavailableException`.
3. `EbankChatbotController` répond :

```http
HTTP/1.1 503 Service Unavailable
Content-Type: text/plain;charset=UTF-8
X-Trace-Id: <traceId>
Retry-After: 30

Le service de crédit est momentanément indisponible. Votre demande n'a pas été enregistrée.
Merci de réessayer dans quelques instants. Référence technique : <traceId>
```

L'interface Angular du bot (`angular-front/src/app/bot-ui`) affiche le corps de la réponse dans
une alerte `Erreur : ...` ; l'utilisateur voit donc le message clair et la référence technique,
sans l'exception Java ni le message `Connection refused`.

### Localiser la panne

| Constat | Conclusion |
|---|---|
| `GET /actuator/health` de la gateway et du bot = `UP` | L'infrastructure d'entrée et l'agent fonctionnent |
| `GET /actuator/health` de `credit-service` (port `8059`) = `DOWN` / connexion refusée | Le microservice cible est bien la source de la panne |
| `traceId` présent dans les logs gateway + bot, absent des logs `credit-service` | L'échec se situe avant le traitement métier, au niveau de l'appel MCP vers `credit-service` |
| Ligne bot `MCP tool call failed ... creditServiceUnavailable=true` puis `returning friendly 503` | Le bot a bien détecté et traduit la panne |
| Après redémarrage de `credit-service`, un nouvel appel aboutit (200) | Le service est rétabli ; le scénario de panne est terminé. Si le premier appel suit immédiatement le redémarrage, il peut renvoyer une erreur `MCP session with server terminated` (session MCP existante invalidée par l'arrêt) : elle est traduite en `503` avec le message client convivial, et un nouvel appel après quelques secondes rétablit la session et aboutit |

Le message client ne contient jamais le détail technique brut : il fournit uniquement une
référence (`traceId`) permettant de retrouver la trace dans les logs.

---

## 6. Démonstration pas à pas

### Prérequis

- Docker démarré (`docker compose up -d` pour Keycloak sur `8180` et Kafka sur `9092`).
- `discovery-service` (`8761`), `customer-service` (`8056`), `ebank-service` (`8057`),
  `notification-service` (`8061`) démarrés.
- `gateway-service` (`9999`), `ebank-bot` (`8060`) et `credit-service` (`8059`) démarrés avec
  le code courant (redémarrer ces services après récupération des modifications).
- Pour `ebank-bot` : `GEMINI_API_KEY` et `TELEGRAM_TOKEN` définis, et `JAVA_HOME` pointant vers
  un JDK 21+ (`release 21`). `gateway-service` et `credit-service` compilent en Java 17.

Exemple de lancement avec capture des logs (un terminal par service) :

```powershell
docker compose up -d

# discovery-service et les autres services (customer, ebank, notification)

# Terminal gateway (JDK 17)
.\mvnw.cmd -f gateway-service\pom.xml spring-boot:run *> "$env:TEMP\ebank-observability\gateway-service.log"

# Terminal credit-service (JDK 17)
.\mvnw.cmd -f credit-service\pom.xml spring-boot:run *> "$env:TEMP\ebank-observability\credit-service.log"

# Terminal ebank-bot (JDK 21+, variables GEMINI_API_KEY et TELEGRAM_TOKEN definies)
$env:JAVA_HOME = "C:\Users\<user>\.jdks\openjdk-26.0.2"   # adapter le chemin
.\mvnw.cmd -f ebank-bot\pom.xml spring-boot:run *> "$env:TEMP\ebank-observability\ebank-bot.log"
```

> Si le quota du modèle `gemini-3.8-flash` est épuisé (`429 Too Many Requests`, par exemple quota
> journalier gratuit atteint), surchargez le modèle pour la démonstration, par exemple :
> `$env:SPRING_AI_GOOGLE_GENAI_CHAT_OPTIONS_MODEL = "gemini-3.1-flash-lite-preview"` (ou
> `gemini-3-flash-preview`) avant de lancer `ebank-bot`. Le quota est propre à chaque modèle et le
> scénario d'observabilité fonctionne avec tout modèle Gemini disponible.

### Scénario nominal — suivre un dépôt de crédit

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1
```

Le script :

1. vérifie la santé de la gateway, du bot et de `credit-service` ;
2. obtient un jeton `CLIENT` (`mohammed` / `client123`) auprès de Keycloak ;
3. envoie au bot un premier message demandant un crédit de `12000 MAD` sur `24` mois pour le
   client `1`, puis un second message de confirmation (`Oui, je confirme.`) ;
4. récupère le `X-Trace-Id` de la réponse et recherche ce `traceId` dans les logs des trois
   services (`gateway-service`, `ebank-bot`, `credit-service`) ;
5. affiche les lignes de logs correspondantes et vérifie que le dépôt a bien atteint
   `credit-service` (`Credit request received` / `Credit request saved`).

Options utiles : `-GatewayLog`, `-BotLog`, `-CreditLog` pour pointer vers vos fichiers de logs,
`-Query "..."` pour envoyer une requête libre à un seul tour, `-ConversationId` pour changer le
préfixe de conversation.

> **Services lancés depuis IntelliJ :** les logs s'affichent dans les consoles *Run* d'IntelliJ et
> non dans les fichiers `%TEMP%\ebank-observability\*.log`. Ajoutez `-SkipLogCheck` pour que le
> script vérifie uniquement la réponse HTTP et le `X-Trace-Id`, puis recherchez ce `traceId`
> (`Ctrl+F`) dans les consoles des trois services. Utilisez `-GatewayLog`, `-BotLog` et
> `-CreditLog` uniquement si les services écrivent réellement dans ces fichiers ; sans cela, les
> traces ne peuvent pas être corrélées par le script.

### Scénario de panne — simuler l'indisponibilité de `credit-service`

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\demo-observability.ps1 -SimulateOutage
```

Le script :

1. identifie le processus à l'écoute sur le port `8059` et arrête `credit-service` ;
2. vérifie que le bot et la gateway restent `UP` et que `credit-service` est `DOWN` ;
3. interroge le chatbot (`Je suis le client 1. Quelles sont mes demandes de credit ?`) via la gateway ;
4. attend **HTTP 503**, `Content-Type: text/plain;charset=UTF-8`, `Retry-After: 30`, un message
   client contenant `indisponible` sans erreur technique brute, et un `X-Trace-Id` identique à la
   référence technique du message ;
5. corrèle le `traceId` dans les logs : présence attendue dans `gateway-service` et
   `ebank-bot`, absence attendue dans `credit-service` ;
6. affiche la localisation de la panne ;
7. redémarre `credit-service` (Maven, jusqu'à 120 s) et vérifie son retour `UP`. Les logs de ce
   redémarrage sont écrits dans `%TEMP%\ebank-observability\credit-service-restart.log` (le
   fichier `.err.log` est créé même s'il reste vide).

> Après ce scénario, `credit-service` tourne avec ses logs dans `credit-service-restart.log` :
> pour enchaîner sur le scénario nominal, indiquez
> `-CreditLog "$env:TEMP\ebank-observability\credit-service-restart.log"`.

Le message retourné au client ressemble à :

```
[chat pendant panne] HTTP 503  X-Trace-Id=3f2a...  Content-Type=text/plain;charset=UTF-8  Retry-After=30
Le service de crédit est momentanément indisponible. Votre demande n'a pas été enregistrée.
Merci de réessayer dans quelques instants. Référence technique : 3f2a...
```

---

## 7. Tests automatisés

| Module | Commande | Tests ajoutés / vérifiés |
|---|---|---|
| `gateway-service` | `.\mvnw.cmd -f gateway-service\pom.xml test` | 12 tests : génération et reprise de `X-Trace-Id`, exposition sur les réponses, CORS et absence de fuite vers les routes protégées |
| `ebank-bot` | `$env:JAVA_HOME="...jdk-21+"; .\mvnw.cmd -f ebank-bot\pom.xml test` | 16 tests : filtre de trace/MDC, customizer MCP (`Authorization` + `X-Trace-Id` + `traceparent`), mapping d'échec MCP (connexion refusée ou session MCP terminée) en 503 UTF-8 avec `Retry-After`, message client et référence |
| `credit-service` | `.\mvnw.cmd -f credit-service\pom.xml test` | 14 tests : filtre de trace/MDC (reprise `X-Trace-Id`, lecture `traceparent`, génération si absent) + suite métier/sécurité existante |

Les tests d'intégration `credit-service` embarquent Kafka et prennent environ une minute.

---

## 8. Choix et limites (contexte pédagogique)

- **Pas de collecteur externe** : le traceId est propagé par en-têtes et corrélé dans les logs.
  C'est suffisant pour localiser une panne et démontrer la traçabilité sans ajouter Zipkin,
  Jaeger ou OpenTelemetry Collector.
- **Pas de spans ni de métriques** : pour une exploitation réelle, ajouter Micrometer Tracing /
  OpenTelemetry (export OTLP ou Zipkin), des spans sur les appels MCP et des métriques
  (latence, taux d'erreur, disponibilité) exposées à Prometheus/Grafana.
- **Journaux locaux** : en production, centraliser les logs (ELK, Loki, etc.) pour rechercher un
  `traceId` sur plusieurs instances ; le motif `%5p [traceId=%X{traceId:-}]` facilite l'indexation.
- **Le traceId n'est pas un secret** : il sert uniquement à corréler des logs. Les logs ne doivent
  pas contenir de données sensibles (jetons, numéros complets, secrets).
- **Mode dégradé contrôlé** : le 503 est volontairement générique pour le client ; le détail
  (cause de transport) reste dans les logs du bot.

---

## 9. Dépannage

| Symptôme | Cause probable / solution |
|---|---|
| `Erreur bot: Failed to generate content` | Clé Gemini absente/expirée, quota `429` ou modèle indisponible. Vérifier `GEMINI_API_KEY` et essayer un autre modèle, par exemple `SPRING_AI_GOOGLE_GENAI_CHAT_OPTIONS_MODEL=gemini-3.1-flash-lite-preview` (le quota gratuit est par modèle et par jour) |
| `MCP session with server terminated` (ou `Erreur bot: ... MCP session ...`) juste après le redémarrage de `credit-service` | L'ancienne session MCP du bot pointe encore vers le serveur arrêté/redémarré. L'erreur est traduite en `503` avec le message client convivial ; relancer l'appel après quelques secondes (le client MCP se reconnecte) ou redémarrer `ebank-bot` |
| HTTP `500` au lieu de `503` pendant la panne | Vérifier `spring.ai.tools.throw-exception-on-error=true` dans `ebank-bot`, redémarrer le bot, consulter la ligne `MCP tool call failed` ou `Unhandled error` |
| `X-Trace-Id` absent de la réponse gateway | Redémarrer `gateway-service` avec le code courant ; une requête `GET /actuator/health` doit renvoyer l'en-tête |
| Pas de `traceId` dans les logs `credit-service` alors que le service est `UP` | Vérifier que l'appel MCP passe par `BotMcpClientConfig` (en-têtes `X-Trace-Id`/`traceparent`) et que le bot a été redémarré |
| Le script `-SimulateOutage` ne trouve pas le processus sur `8059` | `credit-service` n'écoute pas sur ce port (ou port occupé par un autre processus) ; vérifier `Get-NetTCPConnection -LocalPort 8059 -State Listen` |
| `credit-service` ne redémarre pas après la panne simulée | Consulter `%TEMP%\ebank-observability\credit-service-restart.log` et `.err.log` ; vérifier Kafka (`9092`) et `JAVA_HOME` |
| Le message client contient `Connection refused` | Le mapping d'exception n'a pas été appliqué : vérifier que le bot exécute bien le code courant (wrapper `EbankAIAgent` + contrôleur `EbankChatbotController`) |
