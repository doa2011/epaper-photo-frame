import math
import unittest
from tools.power_budget import estimate_backup_runtime, required_capacitance_f

class PowerBudgetTests(unittest.TestCase):
    def test_10f_panel_typical_power_estimate(self):
        e = estimate_backup_runtime(10.0, 2.4, 1.5, 0.85, 0.066)
        self.assertAlmostEqual(e.usable_energy_j, 17.55, places=6)
        self.assertAlmostEqual(e.output_energy_j, 14.9175, places=6)
        self.assertAlmostEqual(e.runtime_s, 226.02272727, places=5)

    def test_high_load_sensitivity(self):
        e = estimate_backup_runtime(10.0, 2.4, 1.5, 0.85, 2.5)
        self.assertAlmostEqual(e.runtime_s, 5.967, places=2)

    def test_required_capacitance_round_trip(self):
        c = required_capacitance_f(0.066, 21, 2.4, 1.5, 0.85)
        e = estimate_backup_runtime(c, 2.4, 1.5, 0.85, 0.066)
        self.assertTrue(math.isclose(e.runtime_s, 21.0, rel_tol=1e-12))

    def test_rejects_invalid_input(self):
        with self.assertRaises(ValueError):
            estimate_backup_runtime(10, 2.4, 2.4, 0.85, 0.066)
        with self.assertRaises(ValueError):
            estimate_backup_runtime(10, 2.4, 1.5, 1.2, 0.066)

if __name__ == "__main__":
    unittest.main()
