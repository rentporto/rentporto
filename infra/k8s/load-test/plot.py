#!/usr/bin/env python3
"""Draws the charts of the load test and prints its table.

Usage: python3 plot.py [results folder] [--lang en|pt]      (needs matplotlib)

It writes capacity.png and autoscaling.png to the results folder, each one only when its results exist.
"""
import argparse
import csv
import json
import re
from collections import defaultdict
from pathlib import Path
from statistics import median

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

TEXT = {
    "en": {
        "offered": "Requests sent per second", "throughput": "Requests answered per second",
        "p95": "Latency p95 (ms)", "ideal": "all answered", "replica": "{} replica", "replicas": "{} replicas",
        "objective": "objective: 500 ms", "minutes": "Minutes since the start", "cpu": "CPU per replica (% of its request)",
        "count": "Replicas ready", "target": "target: 70%", "load": "load on",
    },
    "pt": {
        "offered": "Pedidos enviados por segundo", "throughput": "Pedidos respondidos por segundo",
        "p95": "Latência p95 (ms)", "ideal": "todos respondidos", "replica": "{} réplica", "replicas": "{} réplicas",
        "objective": "objetivo: 500 ms", "minutes": "Minutos desde o início", "cpu": "CPU por réplica (% do request de 100m)",
        "count": "Réplicas prontas", "target": "alvo: 70 %", "load": "com carga",
    },
}
OBJECTIVE_MS = 500
ANSWERED = 0.98  # share of the requests of a step from which the service keeps up with its rate
SHADES = {1: "#9a9a9a", 2: "#5a5a5a", 3: "#111111"}
MARKERS = {1: "o", 2: "s", 3: "^"}
INK, MUTED, GRID = "#1a1a1a", "#666666", "#e4e4e4"

plt.rcParams.update({
    "font.family": "sans-serif", "font.sans-serif": ["Arial", "Liberation Sans", "DejaVu Sans"], "font.size": 10, "text.color": INK,
    "axes.edgecolor": GRID, "axes.labelcolor": MUTED, "xtick.color": MUTED, "ytick.color": MUTED,
    "axes.spines.top": False, "axes.spines.right": False, "axes.grid": True, "grid.color": GRID,
    "grid.linewidth": 0.8, "axes.axisbelow": True, "xtick.major.size": 0, "ytick.major.size": 0,
})


def read_capacity(folder):
    """replicas -> rate -> the measures of every run"""
    results = defaultdict(lambda: defaultdict(list))
    for file in sorted(folder.glob("capacity-r*-*.json")):
        replicas = int(re.match(r"capacity-r(\d+)-", file.name)[1])
        for step in json.loads(file.read_text()):
            results[replicas][step["rate"]].append(step)
    return results


def middle(steps, field):
    return median(step[field] for step in steps)


def draw_capacity(results, folder, text):
    figure, (left, right) = plt.subplots(1, 2, figsize=(9.6, 4.0), constrained_layout=True)
    rates = sorted({rate for by_rate in results.values() for rate in by_rate})
    left.plot([0, rates[-1]], [0, rates[-1]], color=MUTED, linewidth=1, linestyle=(0, (4, 3)))
    left.annotate(text["ideal"], (rates[-1] * 0.60, rates[-1] * 0.60), xytext=(-6, 6), textcoords="offset points",
                  ha="right", color=MUTED, fontsize=9,
                   bbox={"facecolor": "white", "edgecolor": "none", "pad": 1})
    for replicas, by_rate in sorted(results.items()):
        color = SHADES.get(replicas, INK)
        label = text["replica" if replicas == 1 else "replicas"].format(replicas)
        for axis, field in ((left, "throughput"), (right, "p95")):
            axis.plot(rates, [middle(by_rate[rate], field) for rate in rates], color=color, linewidth=2,
                      marker=MARKERS.get(replicas, "o"), markersize=6, markeredgecolor="white", markeredgewidth=1, label=label, zorder=3)
            for rate in rates:  # the line is the median of the runs; the bar, their spread
                values = [step[field] for step in by_rate[rate]]
                axis.plot([rate, rate], [min(values), max(values)], color=color, linewidth=1.2, alpha=0.6, zorder=2)
    right.axhline(OBJECTIVE_MS, color=MUTED, linewidth=1, linestyle=(0, (4, 3)))
    right.annotate(text["objective"], (rates[-1], OBJECTIVE_MS), xytext=(0, 4), textcoords="offset points",
                   ha="right", color=MUTED, fontsize=9,
                   bbox={"facecolor": "white", "edgecolor": "none", "pad": 1})
    right.set_yscale("log")
    right.yaxis.set_major_formatter(matplotlib.ticker.FuncFormatter(lambda value, _: f"{value:g}"))
    for axis, title in ((left, text["throughput"]), (right, text["p95"])):
        axis.set_title(title, loc="left", fontsize=11, fontweight="bold")
        axis.set_xlabel(text["offered"])
        axis.set_xticks(rates)
    left.set_ylim(bottom=0)
    left.set_xlim(left=0)
    left.legend(frameon=False, loc="upper left", fontsize=9)
    figure.savefig(folder / "capacity.png", dpi=200, facecolor="white")


def within_objective(steps, rate):
    """The latency is not enough: k6 does not send the requests above its queue, so they do not count in the p95."""
    return middle(steps, "p95") < OBJECTIVE_MS and middle(steps, "throughput") >= ANSWERED * rate


def print_capacity(results):
    print("replicas  most answered (min-max)   highest rate answered with p95 < objective   p95 of each rate, in ms")
    for replicas, by_rate in sorted(results.items()):
        runs = zip(*([step["throughput"] for step in steps] for steps in by_rate.values()))
        best = [max(run) for run in runs]
        reached = max((rate for rate in by_rate if within_objective(by_rate[rate], rate)), default=0)
        limit = "" if min(best) < ANSWERED * max(by_rate) else ", not saturated"
        latencies = "  ".join(f"{rate}: {middle(by_rate[rate], 'p95'):.0f}" for rate in sorted(by_rate))
        print(f"{replicas:8}  {median(best):.0f} ({min(best):.0f}-{max(best):.0f}) req/s{limit}   {reached} req/s   {latencies}")
    failed = max(step["failed"] for by_rate in results.values() for steps in by_rate.values() for step in steps)
    print(f"highest share of failed requests in a step: {failed:.2%}")


def draw_autoscaling(folder, text):
    with (folder / "autoscaling.csv").open() as file:
        samples = [row for row in csv.DictReader(file) if row["cpu_percent"] and row["ready"]]
    load = json.loads((folder / "autoscaling-load.json").read_text())
    series = json.loads((folder / "autoscaling-p95.json").read_text())["data"]["result"]
    latency = [((time - load["start"]) / 60, float(value)) for time, value in series[0]["values"] if value != "NaN"]
    minutes = [int(row["seconds"]) / 60 for row in samples]
    figure, axes = plt.subplots(3, 1, figsize=(9.6, 6.0), sharex=True, constrained_layout=True)
    for axis in axes:
        axis.axvspan(load["loadStart"] / 60, load["loadEnd"] / 60, color="#efefef", zorder=0)
    axes[0].plot(minutes, [int(row["cpu_percent"]) for row in samples], color=INK, linewidth=2)
    axes[0].axhline(70, color=MUTED, linewidth=1, linestyle=(0, (4, 3)))
    axes[0].annotate(text["target"], (0, 70), xytext=(0, 4), textcoords="offset points", color=MUTED, fontsize=9)
    axes[0].annotate(text["load"], (load["loadStart"] / 60, 0.93), xycoords=("data", "axes fraction"), xytext=(5, 0),
                     textcoords="offset points", color=MUTED, fontsize=9, va="top")
    axes[1].step(minutes, [int(row["ready"]) for row in samples], color=INK, linewidth=2, where="post")
    axes[1].set_yticks([0, 1, 2, 3])
    axes[1].set_ylim(0, 3.4)
    axes[2].plot(*zip(*latency), color=INK, linewidth=2)
    axes[2].set_ylim(bottom=0)
    axes[0].set_ylim(bottom=0)
    axes[2].set_xlabel(text["minutes"])
    for axis, title in zip(axes, (text["cpu"], text["count"], text["p95"])):
        axis.set_title(title, loc="left", fontsize=11, fontweight="bold")
    figure.savefig(folder / "autoscaling.png", dpi=200, facecolor="white")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("results", nargs="?", type=Path, default=Path(__file__).parent / "results")
    parser.add_argument("--lang", choices=TEXT, default="en")
    arguments = parser.parse_args()
    text = TEXT[arguments.lang]
    capacity = read_capacity(arguments.results)
    if capacity:
        draw_capacity(capacity, arguments.results, text)
        print_capacity(capacity)
    if (arguments.results / "autoscaling-p95.json").exists():
        draw_autoscaling(arguments.results, text)


if __name__ == "__main__":
    main()
