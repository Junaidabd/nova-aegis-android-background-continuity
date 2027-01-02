# NOVA Aegis Quant Research Lab — Strategy #05

Standalone Python research companion for the Android paper-trading app.

## Model
- Binance Spot public 1h / 4h / 1d OHLCV candles (default: 1h).
- Long-only EMA20/EMA50 trend-following entries.
- BTCUSDT must independently confirm the bullish EMA trend.
- Exit when the asset loses EMA20 or BTC alignment fails.
- Chronological 70% in-sample / 30% out-of-sample split.
- Configurable per-side fees and slippage; monthly compounded OOS returns.
- No API keys, private endpoints, wallets, or order execution.

## Run
Requires Python 3.9+ and internet access; no third-party packages required.

```bash
python strategy05_backtest.py --symbol ETHUSDT --interval 1h --fee 0.10 --slippage 0.05
```

The default output is `nova_strategy05_report.json`. This research model is an experimental baseline, not a validated production strategy or a profit guarantee. Review sample size, drawdown, fees, market regime sensitivity, and forward paper results before considering any deployment.
