# CI, releases, deployment and operation

Five workflows in `.github/workflows`:

| Workflow | Runs | Does |
|---|---|---|
| **CI** (`ci.yml`) | For every pull request | `Backend`: all backend tests. `Frontend`: lint, tests, types, build. `Whole system in containers`: builds the images, starts everything from nothing, runs the browser tests, checks database isolation and the logs. Any failure fails the pull request |
| **Release** (`release.yml`) | For every change on `main`, or started by hand | The same checks, then publishes exactly the tested images as `ghcr.io/<owner>/<repository>/<service>:<version>`. The version, for example `r12-9560d62`, is the run number and the commit; it never changes afterwards |
| **Deploy** (`deploy.yml`) | Started by hand, after approval | Backs up the data, puts one published version on the server, checks it, and goes back by itself if it does not work |
| **Monitor** (`monitor.yml`) | Twice an hour | Looks at the site from outside. When something is wrong it fails, and GitHub sends a mail |
| **Security scan** (`security.yml`) | Once a week | Looks for known weaknesses in the images of the newest release. When it finds a serious one that has a fix, it fails, and GitHub sends a mail |

On the server:

```text
Internet ── HTTPS ── Nginx ─┬─ /      ── web app         (container, 127.0.0.1:5173)
                            └─ /api/  ── API gateway     (container, 127.0.0.1:8080)
                                            └── four services ── MySQL, Redis   (Docker networks without a way out)
                                                 │   uploaded files: Docker volumes taskflow_task_files, taskflow_project_files
                                                 └── notification-service ── your mail provider (the only way out)
```

## One-time setup

You need a server with **Ubuntu 24.04**, at least **4 GB of memory**, 2 processors and 40 GB of disk, and an address (domain or
subdomain) whose DNS entry points to it. At rest everything together uses about 2 GB.

### 1. Server

On your own computer, make the key that GitHub will use for deployments, and copy it with the setup files to the server:

```bash
ssh-keygen -t ed25519 -N "" -f taskflow-deploy
scp -r infrastructure taskflow-deploy.pub root@taskflow.example.com:
```

On the server (some providers give you another user than `root`; then use that one, here and below, with `sudo` on the server):

```bash
sudo bash infrastructure/scripts/server-setup.sh taskflow.example.com you@example.com taskflow-deploy.pub
```

The script installs Docker, Nginx and Certbot, opens only SSH, HTTP and HTTPS in the firewall, turns off SSH sign-in with
passwords (if you have a key there), gets the certificate, and makes the user `deploy` and `/opt/taskflow/.env` with new random
passwords. It starts the nightly backup and a check every 5 minutes. It can be run again at any time and never replaces `.env`.
At the end it prints the line for `DEPLOY_KNOWN_HOSTS`.

Whoever may use Docker effectively has root rights on that server, and `deploy` may. So keep the private key only in GitHub.

### 2. GitHub

1. **Protect `main`:** Settings → Rules → Rulesets → New branch ruleset for the default branch. Require a pull request, and require
   the status checks `Backend`, `Frontend` and `Whole system in containers`. Without this rule the checks run, but do not stop a merge.
2. **Environment:** Settings → Environments → New environment `production`. Add yourself under *Required reviewers*, and under
   *Deployment branches* allow only `main`.
3. **Secrets of that environment** (not of the repository, so that only an approved deployment can read them):

   | Secret | Value |
   |---|---|
   | `DEPLOY_HOST` | The address of the server |
   | `DEPLOY_USER` | `deploy` |
   | `DEPLOY_SSH_KEY` | Content of the file `taskflow-deploy`; then delete that file |
   | `DEPLOY_KNOWN_HOSTS` | The line printed by `server-setup.sh` |

4. **Variable of the repository:** Settings → Secrets and variables → Actions → *Variables* → `PRODUCTION_URL`, for example
   `https://taskflow.example.com`. It turns on the Monitor workflow and the last check of a deployment.

Nothing else is needed for the registry: GitHub gives each run a token of its own. Application passwords and keys are **not** stored
in GitHub; they are only in `/opt/taskflow/.env` on the server.

### 3. First sign-in

After the first deployment, sign in with your email address and the password from `sudo grep BOOTSTRAP_ADMIN_PASSWORD /opt/taskflow/.env`.
Change it under *Profile*, then delete that line from the file. Once emails work (next step), turn on two-factor sign-in for administrators under
*Profile → Security*, and have a second administrator: they can help each other, see [Locked out](#locked-out).

### 4. Emails (optional)

Without this step nobody gets emails. Everything else works, except the link for a forgotten password and two-factor sign-in, which need them. You need an account at a mail provider that sends for your address. In
`/opt/taskflow/.env` on the server:

```bash
MAIL_HOST=smtp.example.com
MAIL_PORT=587                  # 465 with MAIL_SECURITY=tls
MAIL_SECURITY=starttls
MAIL_USERNAME=...
MAIL_PASSWORD='...'            # single quotes, in case it contains a $ or #
MAIL_FROM='TaskFlow <no-reply@example.com>'
APP_URL=https://taskflow.example.com   # already there if server-setup.sh made the file
```

Then run **Deploy** again with the same version. Assign a task to somebody and look at *System Status* in the web app: it shows how many notifications
were sent by email and how many failed; the reason is in `docker logs taskflow-notification-service-1`. So that emails do not end up as spam, set up SPF and DKIM for the
domain as your provider describes. Many hosting companies block port 25; 587 and 465 usually work.

## Deploy

1. Take the version from the summary of the **Release** run.
2. Actions → **Deploy** → *Run workflow* → enter the version → approve.

The images are fetched while the old version still runs, and databases and uploaded files are backed up. Then the containers are replaced, which
means **a few minutes without service**: as long as the services need to start. The new version counts as working when all
containers are healthy, the start page opens, and the API answers through web app and gateway. The workflow shows only the state of
the containers, not their logs: this repository is public, and so is its output. Logs are on the server.

**If `infrastructure/nginx/taskflow.conf` has changed** (phase A2 did: live updates and uploads), run `server-setup.sh` on the server again
afterwards, as in step 1 of the setup. A deployment does not touch the server's own Nginx. Until then the app works, but asks for news
regularly instead of getting them at once, and refuses files over 1 MB.

The five newest versions stay on the server, and always the running and the previous one; older ones are removed.

## Go back

- **Automatic:** if a new version does not work, the deployment starts the previous one again and reports a failure. A service that
  keeps crashing is noticed after its third restart, anything else after 10 minutes at the latest.
- **By choice:** run **Deploy** with an earlier version.
- **Without GitHub**, on the server as the user `deploy` (`cat /opt/taskflow/previous` shows the last working version):

  ```bash
  bash /opt/taskflow/releases/<version>/infrastructure/scripts/deploy.sh
  ```

  Works without the registry, for the versions that are still on the server.

**The database does not go back.** Migrations only run forward, so every migration must leave the version before it working: add
columns and tables first, and remove old ones one release later. If data was damaged, restore the backup made before the deployment.
What an earlier version cannot show after going back is listed in [DATABASE.md](DATABASE.md#going-back).

## Backup and restore

All four databases and the uploaded files are saved together every night at 02:30 (UTC on most servers) and before every deployment, in
`/opt/taskflow/backups`:

| Name | What |
|---|---|
| `20261230T023000Z_r12-9560d62.sql.gz` | The databases. The name shows time and version |
| `20261230T023000Z_r12-9560d62.files` | The names of the uploaded files that belong to them |
| `files/` | The uploaded files, each only once for all backups, because their content never changes |

Backups of 14 days are kept, and always the newest 7. An uploaded file goes when no backup needs it any more. So uploaded files take
about twice their size on the server's disk, at `/var/lib/docker` and here.

**Copy the whole folder to another computer regularly.** On the server it is lost together with the server. It holds personal data, so
keep the copies protected:

```bash
scp -rp root@taskflow.example.com:/opt/taskflow/backups taskflow-backups
```

**Restore**, on the server as `deploy` (`sudo -iu deploy`). It asks before it starts, saves the present state first, replaces all data, and
brings back the uploaded files that are missing:

```bash
bash /opt/taskflow/releases/$(cat /opt/taskflow/current)/infrastructure/scripts/restore.sh /opt/taskflow/backups/<file>.sql.gz
```

**Server lost:**

1. Set up a new one with `server-setup.sh`, and update `DEPLOY_HOST` and `DEPLOY_KNOWN_HOSTS` on GitHub.
2. Deploy the version in the name of the backup, or a later one.
3. Copy the folder with the backups to the new server, and give it to the user `deploy`:

   ```bash
   scp -rp taskflow-backups/. root@taskflow.example.com:/opt/taskflow/backups/
   ssh root@taskflow.example.com chown -R deploy: /opt/taskflow/backups
   ```

4. Restore it, as above.

The new server has other passwords in `.env`; that does not matter. People keep their own passwords and only have to sign in again.

## Watching it

| What | How |
|---|---|
| Is everything all right? | Every 5 minutes: containers, site and API over HTTPS, certificate (14 days), disk (85 %), memory, age of the last backup. Result: `journalctl -u taskflow-check` |
| Mail when it is not | The Monitor workflow reads `https://<address>/status.txt` ("ok" or "problem" and the time, no details). GitHub mails the person who last changed its schedule. GitHub stops schedules in public repositories after 60 days without activity, and tells you before |
| State of the containers | `docker ps`, memory: `docker stats --no-stream` |
| Is every part working? | *System Status* in the web app, for administrators: MySQL and Redis from each service's point of view, background jobs, events and emails that are waiting |
| Who did what? | *Audit Log* in the web app, for administrators |
| Logs of a service | `docker logs taskflow-task-service-1` (at most 30 MB each), one JSON object per line. Every answer has an `X-Request-Id`; the same number is in the logs of all services and in the audit log. Easier to read, with `jq` installed: `docker logs … \| jq -r '[."@timestamp", .log.level, .message] \| @tsv'` |
| Keep logs longer | Not included. A log collector of your choice (Promtail, Filebeat, Fluent Bit) can read the containers' JSON logs without extra rules |
| Logs of the web server | `/var/log/nginx/` |
| Backups | `journalctl -u taskflow-backup` |

## Locked out

| Who | What helps |
|---|---|
| Forgotten password | *Forgot your password?* on the sign-in page, if emails are set up. Otherwise an administrator sets a new one under *User Management* |
| No codes any more, for example because the mailbox is gone | An administrator turns two-factor sign-in off for the person under *User Management* |
| The only administrator gets no codes, or the mail server is broken | On the server, as below |

```bash
cd /opt/taskflow
docker exec -it taskflow-mysql-1 sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot taskflow_auth'
```
```sql
UPDATE users SET two_factor_enabled = 0 WHERE email = 'you@example.com';
```

After that the password alone is enough. This leaves no entry in the audit log, so note it down, and turn two-factor sign-in on again afterwards.

## Limits on requests

Whoever sends too many requests gets `429` for a while ([numbers](API_CONTRACTS.md#limits-implemented--a3)). To change one, put for example
`RATE_LIMIT_PER_ADDRESS=6000` into `/opt/taskflow/.env` and deploy again. Raise that one if a large office shares one internet address, and
`RATE_LIMIT_SIGN_IN` if many people there sign in at the same minute (with a code, a sign-in counts twice).

The page about the API (`/api/docs`) is off on the server, and should stay off: it helps attackers more than users.

## Security updates

- **By themselves:** the certificate and Ubuntu's security updates.
- **Docker on the server:** `sudo apt update && sudo apt upgrade` now and then (a short outage), and restart the server when Ubuntu
  asks for it. Everything starts again by itself.
- **TaskFlow's images:** when the **Security scan** fails, start **Release** by hand and deploy the new version. It contains the newest
  updates of the base systems. If the scan still fails afterwards, a version in `frontend/Dockerfile`, `backend/Dockerfile`,
  `backend/pom.xml` or `frontend/package.json` has to be raised; its log says which.
- **MySQL and Redis:** their versions are in `infrastructure/docker-compose.yml`. Raise them there now and then, within MySQL 8.4 and Redis 8.
