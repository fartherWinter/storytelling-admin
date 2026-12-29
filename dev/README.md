# Local Docker Environment

Run from PowerShell in the repository root:

```powershell
./scripts/Start-Dev.ps1 -InfraOnly
./scripts/Start-Dev.ps1
```

The first command starts infrastructure and applies the development migrations.
The second also builds and launches admin on http://127.0.0.1:8085.
Use `-SkipBuild` only when the admin JAR is current. Use `-Restart` to stop the
previous admin process created by this script before building and relaunching.

| Service | Loopback Port |
| --- | --- |
| MySQL | 13306 |
| Redis | 16379 |
| MongoDB | 27018 |
| RabbitMQ AMQP / management | 5672 / 15672 |

Dedicated project `storytelling-dev` has its own containers, network, and named
volumes. Existing containers and databases are not reused. Nacos discovery is
disabled for this single-process local launch.
The launcher allows only `http://127.0.0.1:3000` and `http://localhost:3000`
as development CORS origins. Other origins remain rejected.

Credentials are randomly generated once in ignored `.local/dev-credentials.json`.
The initial admin username is `admin`. Read `AdminPassword` locally; do not commit
or paste the file into logs/chat. Preserve this file alongside the Docker volumes.
Deleting it does not reset passwords in existing databases.

Migrations in `dev/database` cover system users/departments/roles/menus/relations
and ERP master data (V001, V002, V004), including the follow-up table required by customer statistics. For full acceptance use [Run-All](../docs/ACCEPTANCE.md).
The shared Flowable engine manages its own tables. Do not batch-import `sql/`,
which contains incompatible and destructive historical scripts.

Applied filenames and SHA-256 checksums are stored in `dev_schema_version`.
Reruns preserve data and reject changed applied migrations; add a new migration
instead. MySQL DDL is not transactional, so a failed migration may need a
forward-only repair. Admin is seeded only if ID 1 is absent, using the existing
legacy salted-MD5 format. A successful login upgrades it to BCrypt.

Logs and the admin PID are stored in `.local/`. A launch message confirms process
creation only; the script then waits up to 180 seconds for
`Started WebApplication`. Local Java and Maven must already be installed.

Run the real backend smoke checks (PowerShell 7):

```powershell
./scripts/Test-Dev.ps1
```

The checks read the answer to an actual API-generated captcha from local Redis
for automation. They do not inject a captcha, bypass login, or mock HTTP/SQL.
They check captcha rejection/replay, login, current user, menus, authenticated
customer CRUD with MySQL persistence checks, and logout token invalidation.
They also exercise allowed loopback preflights and reject an untrusted origin.
Test customer data is removed; only a nonsecret report is written to
`.local/dev-smoke-result.json`. This is not browser or full business acceptance.

Start the UI separately:

```powershell
Set-Location storytelling-ui
npm ci
npm run dev -- --host 127.0.0.1 --port 3000 --strictPort
```

Open `http://127.0.0.1:3000/#/login`. The seeded database menu contains
ERP / Customers only; it does not advertise unsupported business modules.
The UI uses the backend route tree for navigation and keeps locally registered
Vue components. This menu is not a resource-level authorization boundary.

## Optional Integrations

RocketMQ is opt-in with `storytelling.rocketmq.enabled=true`. The default local
environment uses no RocketMQ broker; RabbitMQ remains a separate configured
integration. The enabled RocketMQ path still needs broker-backed acceptance.

Admin excludes the mall WeChat payment service along with its payment
configuration. No payment credentials, certificates, or live transactions are
created by these scripts. Nacos discovery is disabled, not emulated.

Admin uses the existing explicit Brave tracing beans without legacy Sleuth.
No Zipkin collector is started here. Span delivery, distributed propagation,
and all other application entry points still need separate runtime validation.
Do not disable Spring Cloud's compatibility verifier to start other modules.

The baseline is sufficient for local administrator login and customer CRUD,
not inventory, mall, reporting, conferencing, or the standalone workflow app.
Some Mapper statements have both XML and annotation definitions; startup
loading alone is not proof those business queries work.

To stop infrastructure without deleting data:

```powershell
. ./scripts/DevEnvironment.ps1
Initialize-DevEnvironment
docker compose -f compose.dev.yml stop
```

No script here removes volumes or stops unrelated projects.
