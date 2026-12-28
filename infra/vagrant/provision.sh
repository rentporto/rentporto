#!/bin/bash
# Installs in the virtual machine of the Vagrantfile what dev.sh, deploy.sh and the Bruno collection need, and copies
# the project to ~/rentporto. Vagrant runs it as the user vagrant on the first "vagrant up"; "vagrant provision" runs
# it again, without changing a project already copied.
set -euo pipefail

K3D_VERSION=v5.9.0
KUBECTL_VERSION=v1.35.5     # the Kubernetes version that this k3d creates
NODE_MAJOR=22
JDK_MAJOR=25

PROJECT="$HOME/rentporto"
ARCH=$(dpkg --print-architecture)

step() {
    echo
    echo "==> $*"
}

apt_install() {
    sudo apt-get update -q
    sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -q "$@"
}

# Adds an apt repository: its name, the address of its key and its "address suite component".
apt_repository() {
    sudo curl -fsSL -o "/etc/apt/keyrings/$1.asc" "$2"
    echo "deb [arch=$ARCH signed-by=/etc/apt/keyrings/$1.asc] $3" | sudo tee "/etc/apt/sources.list.d/$1.list" >/dev/null
}

# Installs a binary in /usr/local/bin: its name, its address and its SHA-256.
install_binary() {
    local file
    file=$(mktemp)
    curl -fsSL -o "$file" "$2"
    echo "$3  $file" | sha256sum --check --quiet
    sudo install -m 0755 "$file" "/usr/local/bin/$1"
    rm -f "$file"
}

step "Docker"
apt_install ca-certificates curl git openssl python3 docker.io docker-buildx docker-compose-v2
sudo usermod -aG docker "$USER"
# VirtualBox may give the machine a DNS server that does not answer. Docker waits 4 seconds for it on every query, and
# the cluster gives up before that. systemd-resolved stays with a server that answers, so the containers ask it.
sudo mkdir -p /etc/systemd/resolved.conf.d
printf '[Resolve]\nDNSStubListenerExtra=172.17.0.1\n' | sudo tee /etc/systemd/resolved.conf.d/docker.conf >/dev/null
echo '{"dns": ["172.17.0.1"]}' | sudo tee /etc/docker/daemon.json >/dev/null
sudo systemctl restart systemd-resolved docker

step "JDK $JDK_MAJOR and Node.js $NODE_MAJOR"
apt_repository adoptium https://packages.adoptium.net/artifactory/api/gpg/key/public \
    "https://packages.adoptium.net/artifactory/deb $(awk -F= '$1 == "VERSION_CODENAME" {print $2}' /etc/os-release) main"
apt_repository nodesource https://deb.nodesource.com/gpgkey/nodesource.gpg.key \
    "https://deb.nodesource.com/node_$NODE_MAJOR.x nodistro main"
apt_install "temurin-$JDK_MAJOR-jdk" nodejs

step "k3d and kubectl"
k3d_release="https://github.com/k3d-io/k3d/releases/download/$K3D_VERSION"
install_binary k3d "$k3d_release/k3d-linux-$ARCH" \
    "$(curl -fsSL "$k3d_release/checksums.txt" | awk -v file="_dist/k3d-linux-$ARCH" '$2 == file {print $1}')"
kubectl_release="https://dl.k8s.io/release/$KUBECTL_VERSION/bin/linux/$ARCH"
install_binary kubectl "$kubectl_release/kubectl" "$(curl -fsSL "$kubectl_release/kubectl.sha256")"

step "Project"
grep -q rentporto.local /etc/hosts || echo "127.0.0.1 rentporto.local" | sudo tee -a /etc/hosts >/dev/null
if [[ -d "$PROJECT" ]]; then
    echo "$PROJECT already exists, left as it is"
elif git -C /vagrant rev-parse --git-dir >/dev/null 2>&1; then
    # A clone has the line endings and the permissions of Linux, whatever the host, and none of its build output.
    git clone -q /vagrant "$PROJECT"
else
    mkdir "$PROJECT"
    tar -C /vagrant --exclude=target --exclude=.vagrant -cf - . | tar -C "$PROJECT" -xf -
fi

step "Ready"
docker --version
docker compose version
java --version | sed -n 1p
echo "Node.js $(node --version)"
k3d --version | sed -n 1p
kubectl version --client | sed -n 1p
echo
echo "vagrant ssh, then: cd rentporto && ./dev.sh, or ./deploy.sh for the k3d cluster"
