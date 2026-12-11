# Synopsys DC 45nm Single-Run Synthesis Script (Fresh dc_shell per module x freq)
# Usage: MOD=PairSortArray FREQ_TAG=1000MHz PERIOD=1.000 MAX_CORES=2 dc_shell -f synth_single.tcl

set mod       $env(MOD)
set freq_tag  $env(FREQ_TAG)
set period    $env(PERIOD)
set max_cores [expr {[info exists env(MAX_CORES)] ? $env(MAX_CORES) : 2}]

set base_dir    "[expr {[info exists env(DC_WORK_ROOT)] ? $env(DC_WORK_ROOT) : "."}]"
set rtl_dir     "${base_dir}/rtl"
set reports_dir "${base_dir}/reports"
set netlist_dir "${base_dir}/netlist"
set ddc_dir     "${base_dir}/ddc"

set run_name "${mod}_${freq_tag}"
set rpt_dir  "${reports_dir}/${run_name}"
set work_dir "/dev/shm/dc_work_${run_name}"

file mkdir $rpt_dir
file delete -force $work_dir
file mkdir $work_dir

set_host_options -max_cores $max_cores

set_app_var search_path [list . \
    "[expr {[info exists env(FREEPDK45_LIB_DIR)] ? $env(FREEPDK45_LIB_DIR) : "./pdk/FreePDK45/osu_soc/lib/files"}]" \
    "[expr {[info exists env(SYNOPSYS_SYN_LIB)] ? $env(SYNOPSYS_SYN_LIB) : "."}]" \
]
set_app_var target_library    [list "[expr {[info exists env(FREEPDK45_LIB_DIR)] ? $env(FREEPDK45_LIB_DIR) : "./pdk/FreePDK45/osu_soc/lib/files"}]/gscl45nm.db"]
set_app_var synthetic_library [list "dw_foundation.sldb"]
set_app_var link_library      [concat "*" $target_library $synthetic_library]
set_app_var symbol_library    [list]

set_app_var verilogout_no_tri true
set_app_var bus_naming_style {%s[%d]}

define_design_lib WORK -path $work_dir

set t_start [clock seconds]
puts ">>> START ${run_name} (period=${period} ns, cores=${max_cores}) at [clock format $t_start -format {%Y-%m-%d %H:%M:%S}]"

analyze -format verilog "${rtl_dir}/${mod}.v"
elaborate $mod
current_design $mod
link
uniquify

# Apply dont_use cells on gscl45nm
foreach cell_name {CLKBUF1 CLKBUF2 CLKBUF3 TBUFX1 TBUFX2 LATCH DFFNEGX1} {
    set lc [get_lib_cells -quiet "gscl45nm/${cell_name}"]
    if {[sizeof_collection $lc] > 0} {
        set_dont_use $lc
    }
}

# Constraints
set clk_ports [get_ports -quiet clk]
set has_clk [expr {[sizeof_collection $clk_ports] > 0}]

if {$has_clk} {
    create_clock -name clk -period $period $clk_ports
    set_ideal_network $clk_ports
    set_dont_touch_network $clk_ports

    set rst_ports [get_ports -quiet reset]
    if {[sizeof_collection $rst_ports] > 0} {
        set_ideal_network $rst_ports
        set_dont_touch_network $rst_ports
        set_false_path -from $rst_ports
        set excl_ports [add_to_collection $clk_ports $rst_ports]
    } else {
        set excl_ports $clk_ports
    }

    set data_inputs [remove_from_collection [all_inputs] $excl_ports]
    set data_outputs [all_outputs]

    if {[sizeof_collection $data_inputs] > 0} {
        set_input_delay 0.10 -clock clk $data_inputs
        set_driving_cell -lib_cell DFFPOSX1 -pin Q $data_inputs
    }
    if {[sizeof_collection $data_outputs] > 0} {
        set_output_delay 0.10 -clock clk $data_outputs
        set_load 0.005 $data_outputs
    }
    set_max_area 0

    set all_regs [all_registers]
    if {[sizeof_collection $all_regs] > 0} {
        group_path -name REG2REG -from $all_regs -to $all_regs
        if {[sizeof_collection $data_inputs] > 0} {
            group_path -name IN2REG -from $data_inputs -to $all_regs
        }
        if {[sizeof_collection $data_outputs] > 0} {
            group_path -name REG2OUT -from $all_regs -to $data_outputs
        }
    }
    if {[sizeof_collection $data_inputs] > 0 && [sizeof_collection $data_outputs] > 0} {
        group_path -name IN2OUT -from $data_inputs -to $data_outputs
    }
} else {
    create_clock -name vclk -period $period
    set data_inputs [all_inputs]
    set data_outputs [all_outputs]
    set_input_delay 0.10 -clock vclk $data_inputs
    set_driving_cell -lib_cell DFFPOSX1 -pin Q $data_inputs
    set_output_delay 0.10 -clock vclk $data_outputs
    set_load 0.005 $data_outputs
    set_max_delay $period -from $data_inputs -to $data_outputs
    set_max_area 0
}

compile_ultra -no_autoungroup

check_design > "${rpt_dir}/check_design.rpt"
report_qor > "${rpt_dir}/qor.rpt"
report_area -hierarchy -nosplit > "${rpt_dir}/area.rpt"
report_power -analysis_effort medium -nosplit > "${rpt_dir}/power.rpt"
report_timing -path full -delay max -max_paths 5 -nets -nosplit -significant_digits 4 > "${rpt_dir}/timing_worst.rpt"

if {$has_clk} {
    catch { report_timing -group REG2REG -path full -delay max -max_paths 5 -nets -nosplit -significant_digits 4 > "${rpt_dir}/timing_reg2reg.rpt" }
    catch { report_timing -group IN2REG  -path full -delay max -max_paths 5 -nets -nosplit -significant_digits 4 > "${rpt_dir}/timing_in2reg.rpt" }
    catch { report_timing -group REG2OUT -path full -delay max -max_paths 5 -nets -nosplit -significant_digits 4 > "${rpt_dir}/timing_reg2out.rpt" }
    catch { report_timing -group IN2OUT  -path full -delay max -max_paths 5 -nets -nosplit -significant_digits 4 > "${rpt_dir}/timing_in2out.rpt" }
}

write -format verilog -hierarchy -output "${netlist_dir}/${run_name}.v"
write -format ddc -hierarchy -output "${ddc_dir}/${run_name}.ddc"

file delete -force $work_dir

set t_end [clock seconds]
set elapsed [expr {$t_end - $t_start}]
puts "<<< DONE ${run_name} in ${elapsed}s"
exit

