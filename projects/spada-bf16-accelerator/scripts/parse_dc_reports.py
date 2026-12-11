#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Synopsys DC 45nm (FreePDK45 gscl45nm) 综合报告精确解析与汇总脚本
解析全部 20 个 run (10 模块 x 2 频点: 500MHz / 1000MHz)，输出结构化 JSON。
"""

import json
import os
import re
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

NAND2X1_AREA_UM2 = 1.8772  # FreePDK45 gscl45nm NAND2X1 area (um^2)
SCALE_45_TO_28 = (28.0 / 45.0) ** 2  # ~0.38716

MODULES = [
    ("BFetcher", "MPE", True),
    ("PairSortArray", "MPE", True),
    ("MultiplyLane", "MPE", True),
    ("GroupThreshold", "MPE", False),
    ("PQueue", "MPE", True),
    ("BitonicNetwork", "MPE", True),
    ("FlexibleReductionTree", "MPE", True),
    ("ComparatorTree", "APE", True),
    ("Accumulator", "APE", True),
    ("Ape", "APE", True),
]

FREQS = [
    ("500MHz", 2.000),
    ("1000MHz", 1.000),
]

# SPADA 原论文 Table 2 (28nm @ 1GHz) 参考值
SPADA_TABLE2_28NM = {
    "mpe_blocks": {
        "B_fetchers_and_SA": {"paper_28nm_mm2": 0.11, "paper_pct": 26.0, "formula": "8*BFetcher + 4*PairSortArray"},
        "Multipliers": {"paper_28nm_mm2": 0.05, "paper_pct": 12.0, "formula": "8*MultiplyLane"},
        "P_queues_and_Threshold": {"paper_28nm_mm2": 0.09, "paper_pct": 21.0, "formula": "8*PQueue + 1*GroupThreshold"},
        "Bitonic_network": {"paper_28nm_mm2": 0.07, "paper_pct": 16.0, "formula": "1*BitonicNetwork"},
        "Reduction_tree": {"paper_28nm_mm2": 0.11, "paper_pct": 25.0, "formula": "1*FlexibleReductionTree"},
    },
    "single_mpe_28nm_mm2": 0.43,
    "two_mpes_28nm_mm2": 0.86,
    "single_ape_28nm_mm2": 0.025,
    "sixteen_apes_28nm_mm2": 0.40,
}

UNIT_TO_MW = {
    "W": 1e3,
    "mW": 1.0,
    "uW": 1e-3,
    "nW": 1e-6,
    "pW": 1e-9,
    "fW": 1e-12,
}


def to_mw(val: float, unit: str) -> float:
    if unit not in UNIT_TO_MW:
        raise ValueError(f"Unknown power unit: {unit}")
    return val * UNIT_TO_MW[unit]


def parse_area_rpt(path: Path) -> Dict[str, Any]:
    txt = path.read_text(encoding="utf-8", errors="ignore")
    out: Dict[str, Any] = {}

    def grab_float(pat: str) -> Optional[float]:
        m = re.search(pat, txt)
        return float(m.group(1)) if m else None

    def grab_int(pat: str) -> Optional[int]:
        m = re.search(pat, txt)
        return int(m.group(1)) if m else None

    out["comb_area_um2"] = grab_float(r"Combinational area:\s+([0-9.eE+-]+)")
    out["seq_area_um2"] = grab_float(r"Noncombinational area:\s+([0-9.eE+-]+)")
    out["buf_inv_area_um2"] = grab_float(r"Buf/Inv area:\s+([0-9.eE+-]+)")
    out["macro_area_um2"] = grab_float(r"Macro/Black Box area:\s+([0-9.eE+-]+)")
    out["total_area_um2"] = grab_float(r"Total cell area:\s+([0-9.eE+-]+)")
    out["area_rpt_cells"] = grab_int(r"Number of cells:\s+(\d+)")
    out["area_rpt_comb_cells"] = grab_int(r"Number of combinational cells:\s+(\d+)")
    out["area_rpt_seq_cells"] = grab_int(r"Number of sequential cells:\s+(\d+)")
    out["area_rpt_macros"] = grab_int(r"Number of macros/black boxes:\s+(\d+)")
    if out["total_area_um2"] is not None:
        out["ge_nand2"] = round(out["total_area_um2"] / NAND2X1_AREA_UM2, 2)
    return out


def parse_qor_rpt(path: Path) -> Dict[str, Any]:
    txt = path.read_text(encoding="utf-8", errors="ignore")
    out: Dict[str, Any] = {"path_groups": {}}

    # Parse each Timing Path Group block
    group_pat = re.compile(
        r"Timing Path Group '([^']+)'\s*-+\s*(.*?)(?=\n\s*---+\s*\n)",
        re.S,
    )
    for m in group_pat.finditer(txt):
        gname = m.group(1)
        body = m.group(2)

        def gf(label: str) -> Optional[float]:
            mm = re.search(rf"{re.escape(label)}:\s*([0-9.eE+-]+)", body)
            return float(mm.group(1)) if mm else None

        out["path_groups"][gname] = {
            "levels_of_logic": gf("Levels of Logic"),
            "critical_path_length_ns": gf("Critical Path Length"),
            "critical_path_slack_ns": gf("Critical Path Slack"),
            "clk_period_ns": gf("Critical Path Clk Period"),
            "tns_ns": gf("Total Negative Slack"),
            "violating_paths": int(round(gf("No. of Violating Paths") or 0)),
        }

    def gi(label: str) -> Optional[int]:
        mm = re.search(rf"{re.escape(label)}:\s*(\d+)", txt)
        return int(mm.group(1)) if mm else None

    def gf_top(label: str) -> Optional[float]:
        mm = re.search(rf"{re.escape(label)}:\s*([0-9.eE+-]+)", txt)
        return float(mm.group(1)) if mm else None

    out["leaf_cell_count"] = gi("Leaf Cell Count")
    out["comb_cell_count"] = gi("Combinational Cell Count")
    out["seq_cell_count"] = gi("Sequential Cell Count")
    out["buf_inv_cell_count"] = gi("Buf/Inv Cell Count")
    out["macro_count"] = gi("Macro Count")
    out["compile_wall_s"] = gf_top("Overall Compile Wall Clock Time")
    out["compile_cpu_s"] = gf_top("Overall Compile Time")
    m_wns = re.search(
        r"Design\s+WNS:\s*([0-9.eE+-]+)\s+TNS:\s*([0-9.eE+-]+)\s+Number of Violating Paths:\s*(\d+)",
        txt,
    )
    if m_wns:
        out["design_wns_ns"] = float(m_wns.group(1))
        out["design_tns_ns"] = float(m_wns.group(2))
        out["design_violating_paths"] = int(m_wns.group(3))
    return out


def parse_power_rpt(path: Path) -> Dict[str, Any]:
    txt = path.read_text(encoding="utf-8", errors="ignore")
    out: Dict[str, Any] = {}

    m_dyn_u = re.search(r"Dynamic Power Units\s*=\s*1(\w+)", txt)
    m_lkg_u = re.search(r"Leakage Power Units\s*=\s*1(\w+)", txt)
    out["header_dynamic_unit"] = m_dyn_u.group(1) if m_dyn_u else None
    out["header_leakage_unit"] = m_lkg_u.group(1) if m_lkg_u else None

    def grab_pwr(label: str) -> Optional[float]:
        m = re.search(rf"{re.escape(label)}\s*=\s*([0-9.eE+-]+)\s*([munpf]?W)", txt)
        if not m:
            return None
        return to_mw(float(m.group(1)), m.group(2))

    internal_mw = grab_pwr("Cell Internal Power")
    switching_mw = grab_pwr("Net Switching Power")
    dynamic_mw = grab_pwr("Total Dynamic Power")
    leakage_mw = grab_pwr("Cell Leakage Power")

    # Cross-check with Total row at bottom of table
    m_tot = re.search(
        r"^Total\s+([0-9.eE+-]+)\s+([munpf]?W)\s+([0-9.eE+-]+)\s+([munpf]?W)\s+([0-9.eE+-]+)\s+([munpf]?W)\s+([0-9.eE+-]+)\s+([munpf]?W)",
        txt,
        re.M,
    )
    if m_tot:
        table_total_mw = to_mw(float(m_tot.group(7)), m_tot.group(8))
        if leakage_mw is None:
            leakage_mw = to_mw(float(m_tot.group(5)), m_tot.group(6))
        if dynamic_mw is None:
            dynamic_mw = to_mw(float(m_tot.group(1)), m_tot.group(2)) + to_mw(
                float(m_tot.group(3)), m_tot.group(4)
            )
    else:
        table_total_mw = None

    total_mw = (
        table_total_mw
        if table_total_mw is not None
        else ((dynamic_mw or 0.0) + (leakage_mw or 0.0))
    )

    out["internal_power_mw"] = round(internal_mw, 6) if internal_mw is not None else None
    out["switching_power_mw"] = round(switching_mw, 6) if switching_mw is not None else None
    out["dynamic_power_mw"] = round(dynamic_mw, 6) if dynamic_mw is not None else None
    out["leakage_power_mw"] = round(leakage_mw, 6) if leakage_mw is not None else None
    out["leakage_power_uw"] = round(leakage_mw * 1000.0, 4) if leakage_mw is not None else None
    out["total_power_mw"] = round(total_mw, 6) if total_mw is not None else None
    return out


def parse_timing_paths(path: Path) -> List[Dict[str, Any]]:
    if not path.exists():
        return []
    txt = path.read_text(encoding="utf-8", errors="ignore")
    if "No paths." in txt or "Startpoint:" not in txt:
        return []

    blocks = re.split(r"(?=\n\s*Startpoint:)", txt)
    paths: List[Dict[str, Any]] = []
    for blk in blocks:
        if "Startpoint:" not in blk:
            continue
        m_sp = re.search(r"Startpoint:\s*(\S+)", blk)
        m_ep = re.search(r"Endpoint:\s*(\S+)", blk)
        m_grp = re.search(r"Path Group:\s*(\S+)", blk)
        m_arr = re.search(r"data arrival time\s+([0-9.eE+-]+)", blk)
        m_req = re.search(r"data required time\s+([0-9.eE+-]+)", blk)
        m_slk = re.search(r"slack\s+\((MET|VIOLATED)\)\s+([0-9.eE+-]+)", blk)
        m_in_del = re.search(r"input external delay\s+([0-9.eE+-]+)", blk)
        m_out_del = re.search(r"output external delay\s+([0-9.eE+-]+)", blk)
        m_setup = re.search(r"library setup time\s+([0-9.eE+-]+)", blk)
        if not (m_sp and m_ep and m_arr and m_slk):
            continue
        paths.append(
            {
                "startpoint": m_sp.group(1),
                "endpoint": m_ep.group(1),
                "path_group": m_grp.group(1) if m_grp else None,
                "arrival_ns": float(m_arr.group(1)),
                "required_ns": float(m_req.group(1)) if m_req else None,
                "status": m_slk.group(1),
                "slack_ns": float(m_slk.group(2)),
                "input_ext_delay_ns": float(m_in_del.group(1)) if m_in_del else 0.0,
                "output_ext_delay_ns": abs(float(m_out_del.group(1))) if m_out_del else 0.0,
                "setup_ns": abs(float(m_setup.group(1))) if m_setup else 0.0,
            }
        )
    return paths


def summarize_path(p: Dict[str, Any], period_ns: float, qor_groups: Dict[str, Any]) -> Dict[str, Any]:
    t_min_ns = period_ns - p["slack_ns"]
    fmax_mhz = (1000.0 / t_min_ns) if t_min_ns > 0 else None
    grp = p.get("path_group")
    levels = None
    if grp and grp in qor_groups:
        lvl = qor_groups[grp].get("levels_of_logic")
        if lvl is not None:
            levels = int(round(lvl))
    return {
        "path_group": grp,
        "startpoint": p["startpoint"],
        "endpoint": p["endpoint"],
        "arrival_ns": round(p["arrival_ns"], 4),
        "required_ns": round(p["required_ns"], 4) if p["required_ns"] is not None else None,
        "slack_ns": round(p["slack_ns"], 4),
        "status": p["status"],
        "levels_of_logic": levels,
        "min_period_ns": round(t_min_ns, 4),
        "fmax_mhz": round(fmax_mhz, 2) if fmax_mhz is not None else None,
    }


def parse_check_design(path: Path) -> Dict[str, Any]:
    if not path.exists():
        return {"warnings": None, "errors": None}
    txt = path.read_text(encoding="utf-8", errors="ignore")
    warnings = len(re.findall(r"^Warning:", txt, re.M))
    errors = len(re.findall(r"^Error:", txt, re.M))
    has_unmapped = bool(re.search(r"unmapped|unresolved|latch", txt, re.I))
    return {"warnings": warnings, "errors": errors, "mentions_unmapped_or_latch": has_unmapped}


def main() -> None:
    reports_root = Path(
        sys.argv[1]
        if len(sys.argv) > 1
        else r"D:\Paper\Spada\Spada_hardware\2026_11_3_code\asic_synthesis_45nm\reports"
    )
    out_json = Path(
        sys.argv[2]
        if len(sys.argv) > 2
        else r"C:\Users\Administrator\.gemini\antigravity\brain\79a73398-afaf-4e84-9e52-468304cfd5f2\scratch\dc_45nm_results.json"
    )
    out_json.parent.mkdir(parents=True, exist_ok=True)

    runs: Dict[str, Dict[str, Any]] = {}
    missing: List[str] = []

    for mod, domain, has_clk in MODULES:
        runs[mod] = {"domain": domain, "has_clk": has_clk, "freqs": {}}
        for ftag, period_ns in FREQS:
            rdir = reports_root / f"{mod}_{ftag}"
            if not (rdir / "power.rpt").exists() or not (rdir / "area.rpt").exists():
                missing.append(f"{mod}_{ftag}")
                continue

            area = parse_area_rpt(rdir / "area.rpt")
            qor = parse_qor_rpt(rdir / "qor.rpt")
            pwr = parse_power_rpt(rdir / "power.rpt")
            chk = parse_check_design(rdir / "check_design.rpt")

            all_paths = parse_timing_paths(rdir / "timing_worst.rpt")
            for extra in ["timing_reg2reg.rpt", "timing_in2reg.rpt", "timing_reg2out.rpt", "timing_in2out.rpt"]:
                all_paths.extend(parse_timing_paths(rdir / extra))

            global_worst = None
            if all_paths:
                worst_p = min(all_paths, key=lambda x: x["slack_ns"])
                global_worst = summarize_path(worst_p, period_ns, qor["path_groups"])

            reg2reg_paths = parse_timing_paths(rdir / "timing_reg2reg.rpt") if has_clk else []
            reg2reg_worst = (
                summarize_path(min(reg2reg_paths, key=lambda x: x["slack_ns"]), period_ns, qor["path_groups"])
                if reg2reg_paths
                else None
            )

            in2reg_paths = parse_timing_paths(rdir / "timing_in2reg.rpt") if has_clk else []
            in2reg_worst = (
                summarize_path(min(in2reg_paths, key=lambda x: x["slack_ns"]), period_ns, qor["path_groups"])
                if in2reg_paths
                else None
            )

            reg2out_paths = parse_timing_paths(rdir / "timing_reg2out.rpt") if has_clk else []
            reg2out_worst = (
                summarize_path(min(reg2out_paths, key=lambda x: x["slack_ns"]), period_ns, qor["path_groups"])
                if reg2out_paths
                else None
            )

            in2out_paths = parse_timing_paths(rdir / "timing_in2out.rpt") if has_clk else []
            in2out_worst = (
                summarize_path(min(in2out_paths, key=lambda x: x["slack_ns"]), period_ns, qor["path_groups"])
                if in2out_paths
                else None
            )

            runs[mod]["freqs"][ftag] = {
                "target_freq_mhz": int(ftag.replace("MHz", "")),
                "target_period_ns": period_ns,
                "area": {
                    "total_um2": round(area["total_area_um2"], 2) if area["total_area_um2"] is not None else None,
                    "total_mm2": round(area["total_area_um2"] / 1e6, 6) if area["total_area_um2"] is not None else None,
                    "comb_um2": round(area["comb_area_um2"], 2) if area["comb_area_um2"] is not None else None,
                    "seq_um2": round(area["seq_area_um2"], 2) if area["seq_area_um2"] is not None else None,
                    "ge_nand2": area.get("ge_nand2"),
                    "leaf_cells": qor.get("leaf_cell_count"),
                    "comb_cells": qor.get("comb_cell_count"),
                    "ff_count": qor.get("seq_cell_count"),
                    "macro_count": qor.get("macro_count"),
                },
                "power": {
                    "internal_mw": pwr["internal_power_mw"],
                    "switching_mw": pwr["switching_power_mw"],
                    "dynamic_mw": pwr["dynamic_power_mw"],
                    "leakage_mw": pwr["leakage_power_mw"],
                    "leakage_uw": pwr["leakage_power_uw"],
                    "total_mw": pwr["total_power_mw"],
                    "header_dynamic_unit": pwr["header_dynamic_unit"],
                    "header_leakage_unit": pwr["header_leakage_unit"],
                },
                "timing": {
                    "global_worst": global_worst,
                    "reg2reg_worst": reg2reg_worst,
                    "in2reg_worst": in2reg_worst,
                    "reg2out_worst": reg2out_worst,
                    "in2out_worst": in2out_worst,
                    "qor_path_groups": qor["path_groups"],
                    "design_wns_ns": qor.get("design_wns_ns"),
                    "design_tns_ns": qor.get("design_tns_ns"),
                    "design_violating_paths": qor.get("design_violating_paths"),
                },
                "compile_wall_s": qor.get("compile_wall_s"),
                "check_design": chk,
            }

    # Build Single-MPE and Single-APE aggregations at both 500MHz and 1000MHz
    aggregations: Dict[str, Any] = {}
    for ftag, _ in FREQS:
        def get_m(mname: str) -> Optional[Dict[str, Any]]:
            return runs.get(mname, {}).get("freqs", {}).get(ftag)

        req_mpe = ["BFetcher", "PairSortArray", "MultiplyLane", "GroupThreshold", "PQueue", "BitonicNetwork", "FlexibleReductionTree"]
        req_mpe_no_bitonic = ["BFetcher", "PairSortArray", "MultiplyLane", "GroupThreshold", "PQueue", "FlexibleReductionTree"]
        if all(get_m(m) is not None for m in req_mpe):
            weights = {
                "BFetcher": 8,
                "PairSortArray": 4,
                "MultiplyLane": 8,
                "GroupThreshold": 1,
                "PQueue": 8,
                "BitonicNetwork": 1,
                "FlexibleReductionTree": 1,
            }
            block_defs = {
                "B_fetchers_and_SA": [("BFetcher", 8), ("PairSortArray", 4)],
                "Multipliers": [("MultiplyLane", 8)],
                "P_queues_and_Threshold": [("PQueue", 8), ("GroupThreshold", 1)],
                "Bitonic_network": [("BitonicNetwork", 1)],
                "Reduction_tree": [("FlexibleReductionTree", 1)],
            }

            mpe_area_um2 = sum(get_m(m)["area"]["total_um2"] * w for m, w in weights.items())
            mpe_comb_um2 = sum(get_m(m)["area"]["comb_um2"] * w for m, w in weights.items())
            mpe_seq_um2 = sum(get_m(m)["area"]["seq_um2"] * w for m, w in weights.items())
            mpe_ff = sum(get_m(m)["area"]["ff_count"] * w for m, w in weights.items())
            mpe_leaf = sum(get_m(m)["area"]["leaf_cells"] * w for m, w in weights.items())
            mpe_dyn_mw = sum(get_m(m)["power"]["dynamic_mw"] * w for m, w in weights.items())
            mpe_lkg_mw = sum(get_m(m)["power"]["leakage_mw"] * w for m, w in weights.items())
            mpe_tot_mw = sum(get_m(m)["power"]["total_mw"] * w for m, w in weights.items())

            blocks_out = {}
            for bname, items in block_defs.items():
                b_area = sum(get_m(m)["area"]["total_um2"] * w for m, w in items)
                b_pwr = sum(get_m(m)["power"]["total_mw"] * w for m, w in items)
                b_dyn = sum(get_m(m)["power"]["dynamic_mw"] * w for m, w in items)
                b_lkg_uw = sum(get_m(m)["power"]["leakage_uw"] * w for m, w in items)
                ref = SPADA_TABLE2_28NM["mpe_blocks"][bname]
                blocks_out[bname] = {
                    "formula": ref["formula"],
                    "area_45nm_um2": round(b_area, 2),
                    "area_45nm_mm2": round(b_area / 1e6, 4),
                    "area_pct_of_mpe": round(100.0 * b_area / mpe_area_um2, 2),
                    "area_scaled_28nm_mm2": round((b_area / 1e6) * SCALE_45_TO_28, 4),
                    "paper_28nm_mm2": ref["paper_28nm_mm2"],
                    "paper_pct_of_mpe": ref["paper_pct"],
                    "power_total_mw": round(b_pwr, 4),
                    "power_dynamic_mw": round(b_dyn, 4),
                    "power_leakage_uw": round(b_lkg_uw, 2),
                    "power_pct_of_mpe": round(100.0 * b_pwr / mpe_tot_mw, 2),
                }

            mpe_agg = {
                "complete": True,
                "area_45nm_um2": round(mpe_area_um2, 2),
                "area_45nm_mm2": round(mpe_area_um2 / 1e6, 4),
                "area_scaled_28nm_mm2": round((mpe_area_um2 / 1e6) * SCALE_45_TO_28, 4),
                "paper_28nm_mm2": SPADA_TABLE2_28NM["single_mpe_28nm_mm2"],
                "comb_area_um2": round(mpe_comb_um2, 2),
                "seq_area_um2": round(mpe_seq_um2, 2),
                "ge_nand2": round(mpe_area_um2 / NAND2X1_AREA_UM2, 2),
                "leaf_cells": mpe_leaf,
                "ff_count": mpe_ff,
                "power_dynamic_mw": round(mpe_dyn_mw, 4),
                "power_leakage_mw": round(mpe_lkg_mw, 4),
                "power_leakage_uw": round(mpe_lkg_mw * 1000.0, 2),
                "power_total_mw": round(mpe_tot_mw, 4),
                "two_mpes_45nm_mm2": round(2.0 * mpe_area_um2 / 1e6, 4),
                "two_mpes_scaled_28nm_mm2": round(2.0 * (mpe_area_um2 / 1e6) * SCALE_45_TO_28, 4),
                "two_mpes_power_mw": round(2.0 * mpe_tot_mw, 4),
                "blocks_vs_table2": blocks_out,
                "note_group_threshold_um2": get_m("GroupThreshold")["area"]["total_um2"],
            }
        elif all(get_m(m) is not None for m in req_mpe_no_bitonic):
            # Partial 6-module MPE subtotal (excluding pending BitonicNetwork)
            weights = {
                "BFetcher": 8,
                "PairSortArray": 4,
                "MultiplyLane": 8,
                "GroupThreshold": 1,
                "PQueue": 8,
                "FlexibleReductionTree": 1,
            }
            block_defs = {
                "B_fetchers_and_SA": [("BFetcher", 8), ("PairSortArray", 4)],
                "Multipliers": [("MultiplyLane", 8)],
                "P_queues_and_Threshold": [("PQueue", 8), ("GroupThreshold", 1)],
                "Reduction_tree": [("FlexibleReductionTree", 1)],
            }
            sub_area_um2 = sum(get_m(m)["area"]["total_um2"] * w for m, w in weights.items())
            sub_comb_um2 = sum(get_m(m)["area"]["comb_um2"] * w for m, w in weights.items())
            sub_seq_um2 = sum(get_m(m)["area"]["seq_um2"] * w for m, w in weights.items())
            sub_ff = sum(get_m(m)["area"]["ff_count"] * w for m, w in weights.items())
            sub_leaf = sum(get_m(m)["area"]["leaf_cells"] * w for m, w in weights.items())
            sub_dyn_mw = sum(get_m(m)["power"]["dynamic_mw"] * w for m, w in weights.items())
            sub_lkg_mw = sum(get_m(m)["power"]["leakage_mw"] * w for m, w in weights.items())
            sub_tot_mw = sum(get_m(m)["power"]["total_mw"] * w for m, w in weights.items())

            blocks_out = {}
            for bname, items in block_defs.items():
                b_area = sum(get_m(m)["area"]["total_um2"] * w for m, w in items)
                b_pwr = sum(get_m(m)["power"]["total_mw"] * w for m, w in items)
                b_dyn = sum(get_m(m)["power"]["dynamic_mw"] * w for m, w in items)
                b_lkg_uw = sum(get_m(m)["power"]["leakage_uw"] * w for m, w in items)
                ref = SPADA_TABLE2_28NM["mpe_blocks"][bname]
                blocks_out[bname] = {
                    "formula": ref["formula"],
                    "area_45nm_um2": round(b_area, 2),
                    "area_45nm_mm2": round(b_area / 1e6, 4),
                    "area_pct_of_excl_bitonic": round(100.0 * b_area / sub_area_um2, 2),
                    "area_scaled_28nm_mm2": round((b_area / 1e6) * SCALE_45_TO_28, 4),
                    "paper_28nm_mm2": ref["paper_28nm_mm2"],
                    "paper_pct_of_mpe": ref["paper_pct"],
                    "power_total_mw": round(b_pwr, 4),
                    "power_dynamic_mw": round(b_dyn, 4),
                    "power_leakage_uw": round(b_lkg_uw, 2),
                }

            mpe_agg = {
                "complete": False,
                "excluded_pending": ["BitonicNetwork"],
                "subtotal_excl_bitonic_area_45nm_um2": round(sub_area_um2, 2),
                "subtotal_excl_bitonic_area_45nm_mm2": round(sub_area_um2 / 1e6, 4),
                "subtotal_excl_bitonic_area_scaled_28nm_mm2": round((sub_area_um2 / 1e6) * SCALE_45_TO_28, 4),
                "paper_excl_bitonic_28nm_mm2": round(SPADA_TABLE2_28NM["single_mpe_28nm_mm2"] - 0.07, 4),
                "comb_area_um2": round(sub_comb_um2, 2),
                "seq_area_um2": round(sub_seq_um2, 2),
                "ge_nand2": round(sub_area_um2 / NAND2X1_AREA_UM2, 2),
                "leaf_cells": sub_leaf,
                "ff_count": sub_ff,
                "power_dynamic_mw": round(sub_dyn_mw, 4),
                "power_leakage_mw": round(sub_lkg_mw, 4),
                "power_leakage_uw": round(sub_lkg_mw * 1000.0, 2),
                "power_total_mw": round(sub_tot_mw, 4),
                "blocks_vs_table2": blocks_out,
                "note_group_threshold_um2": get_m("GroupThreshold")["area"]["total_um2"],
                "bitonic_live_in_progress_500mhz_snapshot": {
                    "note": "BitonicNetwork_500MHz still running in Global Optimization Phase 91 on fn-13 (PID 28920); BitonicNetwork_1000MHz cancelled per user instruction.",
                    "live_area_45nm_um2_approx": 243004.0,
                    "live_area_scaled_28nm_mm2_approx": round(0.243004 * SCALE_45_TO_28, 4),
                    "live_wns_at_2ns_approx": -2.94,
                    "live_fmax_mhz_approx": round(1000.0 / 4.94, 1),
                    "est_full_mpe_45nm_mm2_approx": round((sub_area_um2 + 243004.0) / 1e6, 4),
                    "est_full_mpe_scaled_28nm_mm2_approx": round(((sub_area_um2 + 243004.0) / 1e6) * SCALE_45_TO_28, 4),
                },
            }
        else:
            mpe_agg = None

        ape_m = get_m("Ape")
        if ape_m is not None:
            ape_area_mm2 = ape_m["area"]["total_um2"] / 1e6
            ape_agg = {
                "area_45nm_um2": ape_m["area"]["total_um2"],
                "area_45nm_mm2": round(ape_area_mm2, 6),
                "area_scaled_28nm_mm2": round(ape_area_mm2 * SCALE_45_TO_28, 6),
                "paper_single_ape_28nm_mm2": SPADA_TABLE2_28NM["single_ape_28nm_mm2"],
                "sixteen_apes_45nm_mm2": round(16.0 * ape_area_mm2, 4),
                "sixteen_apes_scaled_28nm_mm2": round(16.0 * ape_area_mm2 * SCALE_45_TO_28, 4),
                "paper_sixteen_apes_28nm_mm2": SPADA_TABLE2_28NM["sixteen_apes_28nm_mm2"],
                "ge_nand2": ape_m["area"]["ge_nand2"],
                "leaf_cells": ape_m["area"]["leaf_cells"],
                "ff_count": ape_m["area"]["ff_count"],
                "power_dynamic_mw": ape_m["power"]["dynamic_mw"],
                "power_leakage_mw": ape_m["power"]["leakage_mw"],
                "power_leakage_uw": ape_m["power"]["leakage_uw"],
                "power_total_mw": ape_m["power"]["total_mw"],
                "sixteen_apes_power_mw": round(16.0 * ape_m["power"]["total_mw"], 4),
            }
        else:
            ape_agg = None

        aggregations[ftag] = {"single_mpe": mpe_agg, "single_ape": ape_agg}

    result = {
        "metadata": {
            "tool": "Synopsys Design Compiler O-2018.06-SP5-2",
            "library": "FreePDK45 gscl45nm (typical 1.1V, 27C)",
            "nand2x1_area_um2": NAND2X1_AREA_UM2,
            "scale_45nm_to_28nm_factor": round(SCALE_45_TO_28, 6),
            "compile_cmd": "compile_ultra -no_autoungroup",
            "completed_runs": 20 - len(missing),
            "missing_runs": missing,
        },
        "modules": runs,
        "aggregations": aggregations,
        "spada_paper_table2_reference": SPADA_TABLE2_28NM,
    }

    out_json.write_text(json.dumps(result, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Wrote {out_json} (completed={20 - len(missing)}/20, missing={missing})")


if __name__ == "__main__":
    main()
