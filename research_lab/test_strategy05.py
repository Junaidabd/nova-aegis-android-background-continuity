import importlib.util, pathlib, unittest
p=pathlib.Path(__file__).with_name("strategy05_backtest.py")
spec=importlib.util.spec_from_file_location("strategy05",p)
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

class Strategy05Tests(unittest.TestCase):
    def test_ema_rises_for_rising_series(self):
        self.assertGreater(m.ema([float(x) for x in range(1,61)],20),m.ema([float(x) for x in range(1,61)],50))
    def test_monthly_returns_compound(self):
        trades=[{"exit_time":1767225600000,"return_pct":10.0},{"exit_time":1767312000000,"return_pct":-5.0}]
        result=m.monthly_returns(trades)
        self.assertAlmostEqual(result["2026-01"],4.5,places=5)
    def test_no_trades_has_zero_return(self):
        self.assertEqual(m.summarize([],0)["net_return_pct"],0.0)

if __name__=="__main__": unittest.main()
