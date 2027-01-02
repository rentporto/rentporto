#!/bin/bash
# Measures the capacity of the booking-service on the k3d cluster with real traffic: availability searches and quotes.
# k6 runs in a pod and calls the booking-service directly, because the gateway limits each client (ADR-21).
#
# Usage:
#   ./infra/k8s/load-test/run.sh capacity [runs]   the same steps of load on 1, 2 and 3 replicas (default: 1 run)
#   ./infra/k8s/load-test/run.sh autoscaling       a constant load, with the autoscaler on (ADR-28)
#
# In "capacity", three replicas run all the time and are warmed up together, because the JVM answers several times more
# requests once it has compiled its code; a Service of the test sends the load to only 1, 2 or 3 of them. Every second
# run goes through the replicas in the opposite order.
#
# Variables:
#   CPU_LIMIT     CPU limit of each booking-service pod during the test, e.g. 400m. Without it, the pods keep the
#                 limit of the manifest (1 CPU); on a machine with few CPUs, a lower limit keeps the machine from being
#                 the bottleneck, so that the test compares the replicas.
#   RATES         requests per second of each step (default: 100,150,200,300,400,500,600; autoscaling: 150)
#   STEP_SECONDS  length of each step (default: 30; autoscaling: 300)
#   MAX_VUS       requests that k6 keeps waiting for an answer at most (default: 200)
#   WARM_UP_RATE, WARM_UP_SECONDS   load that warms up the three replicas (default: 180 requests/s for 420 s); three
#                 shorter steps before it bring the load up to this rate
#   RESULTS       folder of the results (default: infra/k8s/load-test/results)
#
# It needs the data of the Bruno collection (category ECMR with a rate card), so run the collection first. At the end,
# also when it fails, the autoscaler and the CPU limit go back to the ones of the manifest.
set -euo pipefail
cd "$(dirname "$0")"

if [[ "${1:-}" != capacity && "${1:-}" != autoscaling ]]; then
    sed -n '2,/^set -euo/p' "$(basename "$0")" | sed '$d; s/^# \{0,1\}//'
    exit 1
fi

CLUSTER=rentporto
NAMESPACE=rentporto
JOB=load-test
IMAGE=grafana/k6:1.4.0
REPLICAS=3
RESULTS="${RESULTS:-results}"

kube() {
    kubectl --context "k3d-$CLUSTER" --namespace "$NAMESPACE" "$@"
}

prometheus_range() {
    local query
    query=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1]))' "$1")
    kube exec deployment/prometheus -- \
        wget -qO- "http://localhost:9090/api/v1/query_range?query=$query&start=$2&end=$3&step=15"
}

original_limit=$(kube get deployment booking-service \
    -o jsonpath='{.spec.template.spec.containers[0].resources.limits.cpu}')
original_minimum=$(kube get hpa booking-service -o jsonpath='{.spec.minReplicas}')
original_maximum=$(kube get hpa booking-service -o jsonpath='{.spec.maxReplicas}')

# limit_cpu <limit>: only of the application, because the init container has its own limit
limit_cpu() {
    kube set resources deployment booking-service --containers=booking-service --limits="cpu=$1" >/dev/null
}

autoscaler_between() {
    kube patch hpa booking-service --type merge -p "{\"spec\": {\"minReplicas\": $1, \"maxReplicas\": $2}}" >/dev/null
}

restore() {
    [[ -z "${sampler:-}" ]] || kill "$sampler" 2>/dev/null || true
    kube delete job "$JOB" --ignore-not-found --wait=false >/dev/null || true
    kube delete configmap,service "$JOB" --ignore-not-found >/dev/null || true
    kube label pod -l app.kubernetes.io/name=booking-service "$JOB-" >/dev/null || true
    autoscaler_between "$original_minimum" "$original_maximum" || true
    limit_cpu "$original_limit" || true
}
trap restore EXIT

wait_for_replicas() {
    kube scale deployment booking-service --replicas="$1" >/dev/null
    for _ in $(seq 1 120); do
        if [[ "$(kube get deployment booking-service -o jsonpath='{.status.replicas}/{.status.readyReplicas}')" == "$1/$1" ]]; then
            return 0
        fi
        sleep 3
    done
    echo "FAIL: the booking-service did not reach $1 replicas"
    return 1
}

# send_load_to <n>: the Service of the test selects the first n pods; the booking-service keeps its own Service
send_load_to() {
    kube label pod -l app.kubernetes.io/name=booking-service "$JOB-" >/dev/null
    # shellcheck disable=SC2046
    kube label $(kube get pod -l app.kubernetes.io/name=booking-service --field-selector=status.phase=Running \
        --sort-by=.metadata.name -o name | head -n "$1") "$JOB=on" >/dev/null
    kube apply -f - >/dev/null <<EOF
apiVersion: v1
kind: Service
metadata:
  name: $JOB
spec:
  selector: {$JOB: "on"}
  ports: [{port: 8084}]
EOF
    for _ in $(seq 1 180); do
        [[ "$(kube get endpoints "$JOB" -o jsonpath='{.subsets[*].addresses[*].ip}' 2>/dev/null | wc -w)" -eq "$1" ]] && return 0
        sleep 1
    done
    echo "FAIL: the Service of the test does not have $1 replicas"
    return 1
}

restarts() {
    kube get pod -l app.kubernetes.io/name=booking-service -o jsonpath='{.items[*].status.containerStatuses[0].restartCount}'
}

# run_k6 <service> <rates> <step seconds>: runs the Job and leaves the output of k6 in $output
run_k6() {
    kube delete job "$JOB" --ignore-not-found --wait >/dev/null
    kube create configmap "$JOB" --from-file=quotes.js --dry-run=client -o yaml | kube apply -f - >/dev/null
    kube apply -f - >/dev/null <<EOF
apiVersion: batch/v1
kind: Job
metadata:
  name: $JOB
spec:
  backoffLimit: 0
  template:
    metadata:
      labels:
        app.kubernetes.io/name: $JOB
    spec:
      restartPolicy: Never
      containers:
        - name: k6
          image: $IMAGE
          args: [run, --quiet, --no-usage-report, /scripts/quotes.js]
          env:
            - {name: BASE_URL, value: "http://$1:8084"}
            - {name: RATES, value: "$2"}
            - {name: STEP_SECONDS, value: "$3"}
            - {name: MAX_VUS, value: "${MAX_VUS:-200}"}
          resources:
            requests: {cpu: 100m, memory: 128Mi}
            limits: {cpu: "1", memory: 512Mi}
          volumeMounts:
            - {name: scripts, mountPath: /scripts}
      volumes:
        - name: scripts
          configMap: {name: $JOB}
EOF
    local state=""
    for _ in $(seq 1 400); do
        state=$(kube get job "$JOB" -o jsonpath='{.status.succeeded}/{.status.failed}')
        [[ "$state" != "/" ]] && break
        sleep 5
    done
    output=$(kube logs "job/$JOB" --tail=-1)
    [[ "$state" == "1/" ]] || { echo "FAIL: k6 did not finish"; echo "$output" | tail -20; return 1; }
}

mkdir -p "$RESULTS"
if [[ -n "${CPU_LIMIT:-}" ]]; then
    limit_cpu "$CPU_LIMIT"
fi
kube rollout status deployment/booking-service --timeout=10m >/dev/null

# k3s turns the CPU limits off, with only a warning in its log, when it does not recognise the cgroups of the machine.
quota=$(kube exec deployment/booking-service -c booking-service -- \
    sh -c 'cat /sys/fs/cgroup/cpu.max 2>/dev/null || cat /sys/fs/cgroup/cpu/cpu.cfs_quota_us')
if [[ "$quota" == max* || "$quota" == "-1" ]]; then
    echo "FAIL: this cluster does not enforce the CPU limits; create it with --k3s-arg '--kubelet-arg=cpu-cfs-quota=true@server:*'"
    exit 1
fi

case "${1:-}" in
    capacity)
        autoscaler_between "$REPLICAS" "$REPLICAS"
        wait_for_replicas "$REPLICAS"
        send_load_to "$REPLICAS"
        echo "$(date +%H:%M:%S)  warm-up of the $REPLICAS replicas"
        # With the whole load at once, a cold JVM does not answer its liveness probe: Kubernetes restarts it, cold again.
        rate=${WARM_UP_RATE:-180}
        seconds=${WARM_UP_SECONDS:-420}
        run_k6 "$JOB" "$((rate / 6)),$((rate / 3)),$((rate * 2 / 3))" "$((seconds / 7))"
        run_k6 "$JOB" "$rate" "$seconds"
        restarts_before=$(restarts)
        for run in $(seq 1 "${2:-1}"); do
            order=$(seq 1 "$REPLICAS")
            [[ $((run % 2)) -eq 0 ]] && order=$(seq "$REPLICAS" -1 1)
            for replicas in $order; do
                send_load_to "$replicas"
                echo "$(date +%H:%M:%S)  run $run, load on $replicas replicas"
                run_k6 "$JOB" "${RATES:-100,150,200,300,400,500,600}" "${STEP_SECONDS:-30}"
                if [[ "$(restarts)" != "$restarts_before" ]]; then
                    echo "FAIL: Kubernetes restarted a replica, which did not answer its liveness probe; try a higher CPU_LIMIT or a lower MAX_VUS"
                    exit 1
                fi
                echo "$output" | sed -n 's/^RESULT //p' > "$RESULTS/capacity-r$replicas-$run.json"
            done
        done
        ;;
    autoscaling)
        autoscaler_between "$original_minimum" "$original_maximum"
        wait_for_replicas "$original_minimum"
        started=$(date +%s)
        timeline="$RESULTS/autoscaling.csv"
        echo "seconds,cpu_percent,replicas,ready" > "$timeline"
        (while true; do
            echo "$(($(date +%s) - started)),$(kube get hpa booking-service \
                -o jsonpath='{.status.currentMetrics[0].resource.current.averageUtilization},{.status.desiredReplicas}'),$(kube \
                get deployment booking-service -o jsonpath='{.status.readyReplicas}')" >> "$timeline"
            sleep 5
        done) &
        sampler=$!
        disown "$sampler"  # so that bash does not report its end as an error
        sleep 30
        echo "$(date +%H:%M:%S)  constant load, autoscaler from $original_minimum to $original_maximum replicas"
        load_started=$(($(date +%s) - started))
        run_k6 booking-service "${RATES:-150}" "${STEP_SECONDS:-300}"
        echo "{\"loadStart\": $load_started, \"loadEnd\": $(($(date +%s) - started)), \"start\": $started}" \
            > "$RESULTS/autoscaling-load.json"
        echo "$output" | sed -n 's/^RESULT //p' > "$RESULTS/autoscaling-k6.json"
        sleep 30
        kill "$sampler"
        ended=$(date +%s)
        prometheus_range 'histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{application="booking-service",uri=~"/quotes|/availability"}[1m]))) * 1000' \
            "$started" "$ended" > "$RESULTS/autoscaling-p95.json"
        ;;
esac
echo "OK: results in $(cd "$RESULTS" && pwd)"
