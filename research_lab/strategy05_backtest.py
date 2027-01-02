#!/usr/bin/env python3
"""NOVA Aegis Strategy #05 research backtester (Binance Spot public candles only).

Long-only EMA20/EMA50 trend following with BTC trend alignment.
Chronological 70/30 split, round-trip fee/slippage costs, OOS monthly returns.
No credentials, private endpoints, order placement, or trading execution.
"""
from __future__ import annotations
import argparse, json, math, urllib.parse, urllib.request
from collections import defaultdict
from datetime import datetime, timezone
from typing import Iterable

BASE = "https://api.binance.com/api/v3/klines"

def fetch_klines(symbol: str, interval: str, limit: int = 1000):
    query = urllib.parse.urlencode({"symbol": symbol.upper(), "interval": interval, "limit": limit})
    req = urllib.request.Request(BASE + "?" + query, headers={"User-Agent": "NOVA-Aegis-Quant-Research/2.0"})
    with urllib.request.urlopen(req, timeout=20) as response:
        rows = json.loads(response.read().decode("utf-8"))
    if not isinstance(rows, list) or len(rows) < 100:
        raise RuntimeError(f"Insufficient candles for {symbol}: {len(rows) if isinstance(rows,list) else 'invalid response'}")
    return rows

def ema(values: list[float], period: int) -> float:
    if len(values) < period:
        return math.nan
    k = 2.0 / (period + 1.0)
    value = sum(values[:period]) / period
    for price in values[period:]:
        value = price * k + value * (1.0 - k)
    return value

def summarize(trades: list[dict], max_drawdown: float) -> dict:
    equity = 1.0
    peak = 1.0
    wins = 0
    gross_win = gross_loss = 0.0
    for trade in trades:
        ret = trade["return_pct"] / 100.0
        equity *= 1.0 + ret
        peak = max(peak, equity)
        if ret > 0:
            wins += 1
            gross_win += ret
        else:
            gross_loss += abs(ret)
    return {
        "trades": len(trades),
        "win_rate_pct": 100.0 * wins / len(trades) if trades else 0.0,
        "net_return_pct": (equity - 1.0) * 100.0,
        "profit_factor": gross_win / gross_loss if gross_loss else (None if not gross_win else "infinite"),
        "max_drawdown_pct": max_drawdown * 100.0,
    }

def run_segment(asset: list, btc: list, start: int, end: int, fee_pct: float, slippage_pct: float):
    n = min(len(asset), len(btc), end)
    ac = [float(row[4]) for row in asset[:n]]
    bc = [float(row[4]) for row in btc[:n]]
    cost = (fee_pct + slippage_pct) / 100.0
    trades = []
    in_trade = False
    entry_price = 0.0
    entry_time = 0
    equity = peak = 1.0
    max_dd = 0.0
    for i in range(max(55, start), n):
        a20, a50 = ema(ac[:i+1], 20), ema(ac[:i+1], 50)
        b20, b50 = ema(bc[:i+1], 20), ema(bc[:i+1], 50)
        btc_aligned = bc[i] > b20 and b20 > b50
        enter = ac[i] > a20 and a20 > a50 and btc_aligned
        exit_signal = ac[i] < a20 or not btc_aligned
        if not in_trade and enter:
            entry_price = ac[i] * (1.0 + cost)
            entry_time = int(asset[i][0])
            in_trade = True
        elif in_trade and exit_signal:
            exit_price = ac[i] * (1.0 - cost)
            ret = exit_price / entry_price - 1.0
            trades.append({"entry_time": entry_time, "exit_time": int(asset[i][0]), "return_pct": ret * 100.0})
            equity *= 1.0 + ret
            peak = max(peak, equity)
            max_dd = max(max_dd, (peak - equity) / peak)
            in_trade = False
    if in_trade:
        exit_price = ac[n-1] * (1.0 - cost)
        ret = exit_price / entry_price - 1.0
        trades.append({"entry_time": entry_time, "exit_time": int(asset[n-1][0]), "return_pct": ret * 100.0})
        equity *= 1.0 + ret
        peak = max(peak, equity)
        max_dd = max(max_dd, (peak - equity) / peak)
    return trades, summarize(trades, max_dd)

def monthly_returns(trades: list[dict]) -> dict:
    compounded = defaultdict(lambda: 1.0)
    for trade in trades:
        month = datetime.fromtimestamp(trade["exit_time"] / 1000, timezone.utc).strftime("%Y-%m")
        compounded[month] *= 1.0 + trade["return_pct"] / 100.0
    return {month: (value - 1.0) * 100.0 for month, value in sorted(compounded.items())}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--symbol", default="ETHUSDT")
    parser.add_argument("--interval", choices=("1h", "4h", "1d"), default="1h")
    parser.add_argument("--fee", type=float, default=0.10, help="fee percent per side")
    parser.add_argument("--slippage", type=float, default=0.05, help="slippage percent per side")
    parser.add_argument("--limit", type=int, default=1000)
    parser.add_argument("--output", default="nova_strategy05_report.json")
    args = parser.parse_args()
    if not (0 <= args.fee <= 1 and 0 <= args.slippage <= 1 and 100 <= args.limit <= 1000):
        parser.error("fee/slippage must be 0..1 percent; limit must be 100..1000")
    asset = fetch_klines(args.symbol, args.interval, args.limit)
    btc = fetch_klines("BTCUSDT", args.interval, args.limit)
    n = min(len(asset), len(btc))
    split = int(n * 0.70)
    train_trades, train = run_segment(asset, btc, 0, split, args.fee, args.slippage)
    test_trades, test = run_segment(asset, btc, split, n, args.fee, args.slippage)
    report = {
        "strategy": "NOVA Aegis Strategy #05 - BTC-aligned EMA trend following",
        "symbol": args.symbol.upper(), "benchmark": "BTCUSDT", "interval": args.interval,
        "candles": n, "split": "chronological 70% in-sample / 30% out-of-sample",
        "fee_pct_per_side": args.fee, "slippage_pct_per_side": args.slippage,
        "in_sample": train, "out_of_sample": test,
        "out_of_sample_monthly_returns_pct": monthly_returns(test_trades),
        "out_of_sample_trades_detail": test_trades,
        "disclaimer": "Research simulation only; not a profit guarantee or live trading instruction."
    }
    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)
    print(json.dumps(report, indent=2))
    print(f"\nSaved report: {args.output}")

if __name__ == "__main__":
    main()
