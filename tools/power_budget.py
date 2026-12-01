"""First-order Rev.A supercapacitor energy estimate; not a substitute for ESR/peak tests."""
from dataclasses import dataclass

@dataclass(frozen=True)
class BackupEstimate:
    usable_energy_j: float
    output_energy_j: float
    runtime_s: float


def estimate_backup_runtime(capacitance_f, charge_voltage_v, cutoff_voltage_v, efficiency, load_power_w):
    if capacitance_f <= 0:
        raise ValueError("capacitance_f must be > 0")
    if charge_voltage_v <= cutoff_voltage_v or cutoff_voltage_v < 0:
        raise ValueError("charge_voltage_v must be > cutoff_voltage_v >= 0")
    if not 0 < efficiency <= 1:
        raise ValueError("efficiency must be in (0, 1]")
    if load_power_w <= 0:
        raise ValueError("load_power_w must be > 0")
    usable = 0.5 * capacitance_f * (charge_voltage_v**2 - cutoff_voltage_v**2)
    output = usable * efficiency
    return BackupEstimate(usable, output, output / load_power_w)


def required_capacitance_f(load_power_w, backup_time_s, charge_voltage_v, cutoff_voltage_v, efficiency):
    if load_power_w <= 0 or backup_time_s <= 0:
        raise ValueError("load_power_w and backup_time_s must be > 0")
    if charge_voltage_v <= cutoff_voltage_v or cutoff_voltage_v < 0:
        raise ValueError("charge_voltage_v must be > cutoff_voltage_v >= 0")
    if not 0 < efficiency <= 1:
        raise ValueError("efficiency must be in (0, 1]")
    return 2 * load_power_w * backup_time_s / (efficiency * (charge_voltage_v**2 - cutoff_voltage_v**2))
