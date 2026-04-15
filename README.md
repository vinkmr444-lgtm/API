# Webhook Flat-File Microservice (Java)

This service accepts `POST /webhook` and appends each request as one NDJSON line into a flat file.
It is designed to sit behind AWS ALB for URLs like `https://api.virbm.in/webhook`.

---

## Beginner Guide: Deploy Java Docker on CentOS (Step by Step)

> The steps below include both **CentOS 7 (yum)** and **CentOS Stream/RHEL 8+ (dnf)** paths.

### Step 0) Connect to your CentOS server

```bash
ssh <your-user>@<your-centos-server-ip>
```

### Step 1) Install Docker Engine

Check your OS first:

```bash
cat /etc/redhat-release
```

#### If your server is CentOS 7.x (like `CentOS Linux release 7.8.2003`)

```bash
sudo yum -y update
sudo yum -y install yum-utils device-mapper-persistent-data lvm2
sudo yum-config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
sudo yum -y install docker-ce docker-ce-cli containerd.io
```

#### If your server is CentOS Stream/RHEL 8+ (dnf available)

```bash
sudo dnf -y update
sudo dnf -y install dnf-plugins-core
sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
sudo dnf -y install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```


> ⚠️ Note: CentOS 7 is EOL. Docker still can run there, but for long-term security/stability, plan migration to Rocky/Alma/CentOS Stream 9.

### Step 2) Start and enable Docker

```bash
sudo systemctl enable --now docker
sudo systemctl status docker
```

You should see Docker as `active (running)`.

### Step 3) (Optional) Run Docker without sudo

```bash
sudo usermod -aG docker $USER
newgrp docker
```

### Step 4) Create application folder

```bash
sudo mkdir -p /opt/webhook-file-sink
sudo chown -R $USER:$USER /opt/webhook-file-sink
cd /opt/webhook-file-sink
```

### Step 5) Copy project files to server

First, find the exact local path of this repo on your machine:

```bash
# run inside the repo folder on your laptop/workstation
pwd
# optional: confirms git project root
git rev-parse --show-toplevel
```

Use that output in `scp` (replace `<LOCAL_REPO_PATH>`):

```bash
scp -r <LOCAL_REPO_PATH>/* <your-user>@<your-centos-server-ip>:/opt/webhook-file-sink/
```

Example:

```bash
scp -r /home/you/projects/API/* root@10.0.1.25:/opt/webhook-file-sink/
```

If you are already in the repo directory, you can also use:

```bash
scp -r ./* <your-user>@<your-centos-server-ip>:/opt/webhook-file-sink/
```

Then SSH back into server and go to folder:

```bash
cd /opt/webhook-file-sink
```

### Step 6) Build Docker image

```bash
docker build -t webhook-file-sink-java:1.0.0 .
```

### Step 7) Create host directory for flat file output

```bash
sudo mkdir -p /var/lib/webhook-file-sink
sudo chown -R $USER:$USER /var/lib/webhook-file-sink
```

### Step 8) Run container

```bash
docker run -d \
  --name webhook-file-sink \
  --restart unless-stopped \
  -p 8000:8000 \
  -e PORT=8000 \
  -e WEBHOOK_FILE_PATH=/data/webhook-events.ndjson \
  -v /var/lib/webhook-file-sink:/data \
  webhook-file-sink-java:1.0.0
```

### Step 9) Verify service health

```bash
curl -i http://127.0.0.1:8000/healthz
```

Expected: HTTP `200` and body `{"status":"ok"}`.

### Step 10) Send test webhook event

```bash
curl -i -X POST http://127.0.0.1:8000/webhook \
  -H 'Content-Type: application/json' \
  -d '{"event":"invoice.created","id":"inv_001"}'
```

Expected: HTTP `202` and body `{"status":"accepted"}`.

### Step 11) Check flat file output on host

```bash
tail -n 5 /var/lib/webhook-file-sink/webhook-events.ndjson
```

You should see one JSON line per webhook request.

### Step 12) Configure firewalld (if enabled)

```bash
sudo firewall-cmd --permanent --add-port=8000/tcp
sudo firewall-cmd --reload
```

> If ALB reaches this host through private networking + security groups, you may not need to expose this publicly.

### Step 13) Configure AWS ALB target group

- Target type: instance or IP (your setup).
- Protocol: HTTP
- Port: `8000`
- Health check path: `/healthz`
- Listener rule: `/webhook` forwarded to this target group.

### Step 14) Operational commands

```bash
# View running container
docker ps

# View logs
docker logs -f webhook-file-sink

# Restart
docker restart webhook-file-sink

# Stop
docker stop webhook-file-sink

# Remove (container only)
docker rm webhook-file-sink
```

---

## Quick one-command deploy script

You can also use:

```bash
bash deploy/scripts/deploy_docker_centos.sh
```

Then edit environment values as needed.

---

## Local run without Docker (optional)

```bash
mkdir -p out
javac -d out src/main/java/in/virbm/webhook/WebhookServer.java
PORT=8000 WEBHOOK_FILE_PATH=./webhook-events.ndjson java -cp out in.virbm.webhook.WebhookServer
```

## Docker (manual)

```bash
docker build -t webhook-file-sink-java .
docker run --rm -p 8000:8000 -e WEBHOOK_FILE_PATH=/data/events.ndjson webhook-file-sink-java
```

## Environment variables

- `PORT` (default: `8000`)
- `WEBHOOK_FILE_PATH` (default: `/var/log/webhook-events.ndjson`)
