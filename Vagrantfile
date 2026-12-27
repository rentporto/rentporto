# Virtual machine with everything RentPorto needs: Docker, JDK 25, k3d, kubectl and Node.js. It works on ARM (Apple
# Silicon) and on Intel/AMD hosts: Vagrant downloads the box of the architecture of the host.
#
# Usage:
#   vagrant up        create the machine (the first time) and start it
#   vagrant ssh       open a terminal in it; the project is in ~/rentporto
#   vagrant halt      stop it, keeping the data
#   vagrant destroy   delete it, with its data
#
# RENTPORTO_VM_MEMORY (in MB) and RENTPORTO_VM_CPUS change its size.

# Port of the machine => port of the host. When a port of the host is taken, Vagrant chooses another one and prints it.
PORTS = {
  "k3d" => [80, 8000],
  "gateway" => [8080, 8080],
  "grafana" => [3000, 3000],
  "mailpit" => [8025, 8025],
  "prometheus" => [9090, 9090],
  "zipkin" => [9411, 9411],
  "rabbitmq" => [15672, 15672]
}

# On macOS 27, Vagrant 2.4.9 takes every port of the host for one in use, and does not start the machine
# (https://github.com/hashicorp/vagrant/issues/13845). This does the same check in a way that also works there.
if Vagrant::Util::Platform.darwin?
  module Vagrant::Util::IsPortOpen
    def is_port_open?(host, port)
      TCPSocket.new(host, port, connect_timeout: 0.1).close
      true
    rescue SystemCallError
      false
    end
  end
end

Vagrant.configure("2") do |config|
  # Copies of the boxes in a release of this repository, since Vagrant Cloud closes on 31 December 2026.
  config.vm.box = "bento/ubuntu-24.04"
  config.vm.box_version = "202510.26.0"
  config.vm.box_url = File.join(__dir__, "infra/vagrant/ubuntu-24.04.json")
  config.vm.hostname = "rentporto"
  config.vm.boot_timeout = 600

  # Without the shared folder in /etc/fstab, the machine also starts outside Vagrant, when it is exported to an .ova.
  config.vm.allow_fstab_modification = false

  PORTS.each do |name, (guest, host)|
    config.vm.network "forwarded_port", id: name, guest: guest, host: host, host_ip: "127.0.0.1", auto_correct: true
  end

  config.vm.provider "virtualbox" do |vb|
    vb.name = "rentporto"
    vb.memory = Integer(ENV.fetch("RENTPORTO_VM_MEMORY", "12288"))
    vb.cpus = Integer(ENV.fetch("RENTPORTO_VM_CPUS", "4"))
  end

  config.vm.provision "shell", path: "infra/vagrant/provision.sh", privileged: false
end
