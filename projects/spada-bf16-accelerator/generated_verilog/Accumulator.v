// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : Accumulator

`timescale 1ns/1ps

module Accumulator (
  input  wire          io_input_valid,
  output reg           io_input_ready,
  input  wire [31:0]   io_input_payload_row,
  input  wire [31:0]   io_input_payload_col,
  input  wire [15:0]   io_input_payload_value,
  input  wire [15:0]   io_input_payload_task,
  input  wire          io_input_payload_last,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [31:0]   io_output_payload_row,
  output wire [31:0]   io_output_payload_col,
  output wire [15:0]   io_output_payload_value,
  output wire [15:0]   io_output_payload_task,
  output wire          io_output_payload_last,
  input  wire          io_start,
  input  wire          io_flush,
  output wire          io_done,
  output wire          io_idle,
  input  wire          clk,
  input  wire          reset
);
  localparam AccState_EMPTY = 2'd0;
  localparam AccState_HOLD_CURRENT = 2'd1;
  localparam AccState_WAIT_ADD = 2'd2;
  localparam AccState_EMIT_CURRENT = 2'd3;

  reg                 bfAdder_io_input_valid;
  wire                bfAdder_io_output_ready;
  wire                bfAdder_io_input_ready;
  wire                bfAdder_io_output_valid;
  wire       [15:0]   bfAdder_io_output_payload;
  reg        [1:0]    stateReg;
  reg        [31:0]   currentElemReg_row;
  reg        [31:0]   currentElemReg_col;
  reg        [15:0]   currentElemReg_value;
  reg        [15:0]   currentElemReg_task;
  reg                 currentElemReg_last;
  reg        [31:0]   nextElemReg_row;
  reg        [31:0]   nextElemReg_col;
  reg        [15:0]   nextElemReg_value;
  reg        [15:0]   nextElemReg_task;
  reg                 nextElemReg_last;
  reg                 hasNextElemReg;
  reg                 flushPendingReg;
  reg                 completedReg;
  wire                isSameKey;
  wire                io_input_fire;
  wire                when_Accumulator_l81;
  wire                when_Accumulator_l87;
  wire                io_output_fire;
  wire                io_output_fire_1;
  wire                when_Accumulator_l124;
  `ifndef SYNTHESIS
  reg [95:0] stateReg_string;
  `endif


  Bf16Add bfAdder (
    .io_input_valid     (bfAdder_io_input_valid         ), //i
    .io_input_ready     (bfAdder_io_input_ready         ), //o
    .io_input_payload_a (currentElemReg_value[15:0]     ), //i
    .io_input_payload_b (io_input_payload_value[15:0]   ), //i
    .io_output_valid    (bfAdder_io_output_valid        ), //o
    .io_output_ready    (bfAdder_io_output_ready        ), //i
    .io_output_payload  (bfAdder_io_output_payload[15:0]), //o
    .clk                (clk                            ), //i
    .reset              (reset                          )  //i
  );
  `ifndef SYNTHESIS
  always @(*) begin
    case(stateReg)
      AccState_EMPTY : stateReg_string = "EMPTY       ";
      AccState_HOLD_CURRENT : stateReg_string = "HOLD_CURRENT";
      AccState_WAIT_ADD : stateReg_string = "WAIT_ADD    ";
      AccState_EMIT_CURRENT : stateReg_string = "EMIT_CURRENT";
      default : stateReg_string = "????????????";
    endcase
  end
  `endif

  assign isSameKey = (((io_input_payload_row == currentElemReg_row) && (io_input_payload_task == currentElemReg_task)) && (io_input_payload_col == currentElemReg_col));
  always @(*) begin
    io_input_ready = 1'b0;
    case(stateReg)
      AccState_EMPTY : begin
        io_input_ready = (((! flushPendingReg) && (! io_flush)) && (! completedReg));
      end
      AccState_HOLD_CURRENT : begin
        if(!when_Accumulator_l87) begin
          if(isSameKey) begin
            io_input_ready = bfAdder_io_input_ready;
          end else begin
            io_input_ready = 1'b1;
          end
        end
      end
      AccState_WAIT_ADD : begin
      end
      default : begin
      end
    endcase
  end

  assign io_output_valid = (stateReg == AccState_EMIT_CURRENT);
  assign io_output_payload_row = currentElemReg_row;
  assign io_output_payload_col = currentElemReg_col;
  assign io_output_payload_value = currentElemReg_value;
  assign io_output_payload_task = currentElemReg_task;
  assign io_output_payload_last = currentElemReg_last;
  always @(*) begin
    bfAdder_io_input_valid = 1'b0;
    case(stateReg)
      AccState_EMPTY : begin
      end
      AccState_HOLD_CURRENT : begin
        if(!when_Accumulator_l87) begin
          if(isSameKey) begin
            bfAdder_io_input_valid = io_input_valid;
          end
        end
      end
      AccState_WAIT_ADD : begin
      end
      default : begin
      end
    endcase
  end

  assign bfAdder_io_output_ready = (stateReg == AccState_WAIT_ADD);
  assign io_done = completedReg;
  assign io_idle = (stateReg == AccState_EMPTY);
  assign io_input_fire = (io_input_valid && io_input_ready);
  assign when_Accumulator_l81 = (flushPendingReg || io_flush);
  assign when_Accumulator_l87 = (flushPendingReg || io_flush);
  assign io_output_fire = (bfAdder_io_output_valid && bfAdder_io_output_ready);
  assign io_output_fire_1 = (io_output_valid && io_output_ready);
  assign when_Accumulator_l124 = (flushPendingReg || io_flush);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      stateReg <= AccState_EMPTY;
      hasNextElemReg <= 1'b0;
      flushPendingReg <= 1'b0;
      completedReg <= 1'b0;
    end else begin
      if(io_flush) begin
        flushPendingReg <= 1'b1;
      end
      case(stateReg)
        AccState_EMPTY : begin
          if(io_input_fire) begin
            stateReg <= AccState_HOLD_CURRENT;
          end
          if(when_Accumulator_l81) begin
            completedReg <= 1'b1;
          end
        end
        AccState_HOLD_CURRENT : begin
          if(when_Accumulator_l87) begin
            stateReg <= AccState_EMIT_CURRENT;
          end else begin
            if(isSameKey) begin
              if(io_input_fire) begin
                stateReg <= AccState_WAIT_ADD;
              end
            end else begin
              if(io_input_fire) begin
                hasNextElemReg <= 1'b1;
                stateReg <= AccState_EMIT_CURRENT;
              end
            end
          end
        end
        AccState_WAIT_ADD : begin
          if(io_output_fire) begin
            stateReg <= AccState_HOLD_CURRENT;
          end
        end
        default : begin
          if(io_output_fire_1) begin
            if(hasNextElemReg) begin
              hasNextElemReg <= 1'b0;
              stateReg <= AccState_HOLD_CURRENT;
            end else begin
              stateReg <= AccState_EMPTY;
              if(when_Accumulator_l124) begin
                completedReg <= 1'b1;
              end
            end
          end
        end
      endcase
      if(io_start) begin
        `ifndef SYNTHESIS
          `ifdef FORMAL
            assert((stateReg == AccState_EMPTY)); // Accumulator.scala:L134
          `else
            if(!(stateReg == AccState_EMPTY)) begin
              $display("FAILURE Accumulator 启动时必须处于 EMPTY 空闲状态"); // Accumulator.scala:L134
              $finish;
            end
          `endif
        `endif
        stateReg <= AccState_EMPTY;
        hasNextElemReg <= 1'b0;
        flushPendingReg <= 1'b0;
        completedReg <= 1'b0;
      end
    end
  end

  always @(posedge clk) begin
    case(stateReg)
      AccState_EMPTY : begin
        if(io_input_fire) begin
          currentElemReg_row <= io_input_payload_row;
          currentElemReg_task <= io_input_payload_task;
          currentElemReg_col <= io_input_payload_col;
          currentElemReg_value <= io_input_payload_value;
          currentElemReg_last <= 1'b0;
        end
      end
      AccState_HOLD_CURRENT : begin
        if(when_Accumulator_l87) begin
          currentElemReg_last <= 1'b1;
        end else begin
          if(!isSameKey) begin
            if(io_input_fire) begin
              nextElemReg_row <= io_input_payload_row;
              nextElemReg_col <= io_input_payload_col;
              nextElemReg_value <= io_input_payload_value;
              nextElemReg_task <= io_input_payload_task;
              nextElemReg_last <= io_input_payload_last;
              currentElemReg_last <= ((io_input_payload_row != currentElemReg_row) || (io_input_payload_task != currentElemReg_task));
            end
          end
        end
      end
      AccState_WAIT_ADD : begin
        if(io_output_fire) begin
          currentElemReg_value <= bfAdder_io_output_payload;
        end
      end
      default : begin
        if(io_output_fire_1) begin
          if(hasNextElemReg) begin
            currentElemReg_row <= nextElemReg_row;
            currentElemReg_task <= nextElemReg_task;
            currentElemReg_col <= nextElemReg_col;
            currentElemReg_value <= nextElemReg_value;
            currentElemReg_last <= 1'b0;
          end
        end
      end
    endcase
  end


endmodule

module Bf16Add (
  input  wire          io_input_valid,
  output wire          io_input_ready,
  input  wire [15:0]   io_input_payload_a,
  input  wire [15:0]   io_input_payload_b,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [15:0]   io_output_payload,
  input  wire          clk,
  input  wire          reset
);

  wire       [9:0]    _zz_io_input_translated_payload_largeExp_1;
  wire       [3:0]    _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign;
  wire       [10:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2;
  wire       [3:0]    _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2_1;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_1;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_2;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_3;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_4;
  wire       [11:0]   _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_5;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_1;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_2;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_3;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_4;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_5;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_6;
  wire       [8:0]    _zz__zz_when_Bf16Arithmetic_l96;
  wire       [7:0]    _zz__zz_when_Bf16Arithmetic_l96_1;
  wire       [8:0]    _zz__zz_when_Bf16Arithmetic_l96_2;
  wire       [0:0]    _zz__zz_when_Bf16Arithmetic_l96_3;
  wire       [9:0]    _zz__zz_when_Bf16Arithmetic_l96_2_1;
  wire       [9:0]    _zz__zz_when_Bf16Arithmetic_l96_2_2;
  wire       [0:0]    _zz__zz_when_Bf16Arithmetic_l96_2_3;
  wire       [7:0]    _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1;
  wire       [9:0]    _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1;
  wire       [15:0]   _zz_io_input_translated_payload_aSign;
  wire       [15:0]   _zz_io_input_translated_payload_bSign;
  wire                _zz_io_input_translated_payload_aSign_1;
  wire                _zz_io_input_translated_payload_bSign_1;
  wire                _zz_io_input_translated_payload_specialInf;
  wire                _zz_io_input_translated_payload_specialInf_1;
  wire                _zz_io_input_translated_payload_specialInf_2;
  wire                _zz_io_input_translated_payload_specialInf_3;
  wire                _zz_io_input_translated_payload_specialInf_4;
  wire                _zz_io_input_translated_payload_largeSign;
  wire       [15:0]   _zz_io_input_translated_payload_largeSign_1;
  wire       [15:0]   _zz_io_input_translated_payload_expDiff;
  wire       [7:0]    _zz_io_input_translated_payload_largeExp;
  wire                io_input_translated_valid;
  reg                 io_input_translated_ready;
  wire                io_input_translated_payload_aSign;
  wire                io_input_translated_payload_bSign;
  wire                io_input_translated_payload_largeSign;
  wire                io_input_translated_payload_sameSign;
  wire       [9:0]    io_input_translated_payload_largeExp;
  wire       [7:0]    io_input_translated_payload_expDiff;
  wire       [10:0]   io_input_translated_payload_largeSig11;
  wire       [10:0]   io_input_translated_payload_smallSig11;
  wire                io_input_translated_payload_specialInf;
  wire                io_input_translated_payload_specialInfSign;
  wire                io_input_translated_payload_specialNaN;
  wire                io_input_translated_m2sPipe_valid;
  wire                io_input_translated_m2sPipe_ready;
  wire                io_input_translated_m2sPipe_payload_aSign;
  wire                io_input_translated_m2sPipe_payload_bSign;
  wire                io_input_translated_m2sPipe_payload_largeSign;
  wire                io_input_translated_m2sPipe_payload_sameSign;
  wire       [9:0]    io_input_translated_m2sPipe_payload_largeExp;
  wire       [7:0]    io_input_translated_m2sPipe_payload_expDiff;
  wire       [10:0]   io_input_translated_m2sPipe_payload_largeSig11;
  wire       [10:0]   io_input_translated_m2sPipe_payload_smallSig11;
  wire                io_input_translated_m2sPipe_payload_specialInf;
  wire                io_input_translated_m2sPipe_payload_specialInfSign;
  wire                io_input_translated_m2sPipe_payload_specialNaN;
  reg                 io_input_translated_rValid;
  reg                 io_input_translated_rData_aSign;
  reg                 io_input_translated_rData_bSign;
  reg                 io_input_translated_rData_largeSign;
  reg                 io_input_translated_rData_sameSign;
  reg        [9:0]    io_input_translated_rData_largeExp;
  reg        [7:0]    io_input_translated_rData_expDiff;
  reg        [10:0]   io_input_translated_rData_largeSig11;
  reg        [10:0]   io_input_translated_rData_smallSig11;
  reg                 io_input_translated_rData_specialInf;
  reg                 io_input_translated_rData_specialInfSign;
  reg                 io_input_translated_rData_specialNaN;
  wire                when_Stream_l477;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_resultSign;
  wire       [10:0]   _zz_io_input_translated_m2sPipe_translated_payload_resultSign_1;
  wire       [10:0]   _zz_io_input_translated_m2sPipe_translated_payload_resultSign_2;
  wire       [11:0]   _zz_io_input_translated_m2sPipe_translated_payload_resultSign_3;
  wire                _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp;
  wire       [10:0]   _zz_io_input_translated_m2sPipe_translated_payload_resultSign_4;
  wire       [15:0]   _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig;
  wire       [7:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_1;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_2;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_3;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_4;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_5;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_6;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_7;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_8;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_9;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_10;
  wire       [2:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_11;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_12;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_13;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_14;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_15;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_16;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_17;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_18;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_19;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_20;
  wire       [2:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_21;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_22;
  wire       [7:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_23;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_24;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_25;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_26;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_27;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_28;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_29;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_30;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_31;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_32;
  wire       [2:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_33;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_34;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_35;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_36;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_37;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_38;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_39;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_40;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_41;
  wire       [1:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_42;
  wire       [2:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_43;
  wire       [3:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_44;
  wire       [4:0]    _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_45;
  wire                io_input_translated_m2sPipe_translated_valid;
  reg                 io_input_translated_m2sPipe_translated_ready;
  wire                io_input_translated_m2sPipe_translated_payload_resultSign;
  wire       [10:0]   io_input_translated_m2sPipe_translated_payload_normalizedSig;
  wire       [9:0]    io_input_translated_m2sPipe_translated_payload_normalizedExp;
  wire                io_input_translated_m2sPipe_translated_payload_specialInf;
  wire                io_input_translated_m2sPipe_translated_payload_specialInfSign;
  wire                io_input_translated_m2sPipe_translated_payload_specialNaN;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_valid;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_ready;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign;
  wire       [10:0]   io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig;
  wire       [9:0]    io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedExp;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInfSign;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialNaN;
  reg                 io_input_translated_m2sPipe_translated_rValid;
  reg                 io_input_translated_m2sPipe_translated_rData_resultSign;
  reg        [10:0]   io_input_translated_m2sPipe_translated_rData_normalizedSig;
  reg        [9:0]    io_input_translated_m2sPipe_translated_rData_normalizedExp;
  reg                 io_input_translated_m2sPipe_translated_rData_specialInf;
  reg                 io_input_translated_m2sPipe_translated_rData_specialInfSign;
  reg                 io_input_translated_m2sPipe_translated_rData_specialNaN;
  wire                when_Stream_l477_1;
  reg        [15:0]   _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload;
  wire       [8:0]    _zz_when_Bf16Arithmetic_l96;
  wire                _zz_when_Bf16Arithmetic_l96_1;
  wire       [9:0]    _zz_when_Bf16Arithmetic_l96_2;
  wire       [7:0]    _zz_when_Bf16Arithmetic_l96_3;
  reg        [15:0]   _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1;
  wire                when_Bf16Arithmetic_l96;
  wire                when_Bf16Arithmetic_l99;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_translated_valid;
  reg                 io_input_translated_m2sPipe_translated_m2sPipe_translated_ready;
  wire       [15:0]   io_input_translated_m2sPipe_translated_m2sPipe_translated_payload;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_valid;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_ready;
  wire       [15:0]   io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_payload;
  reg                 io_input_translated_m2sPipe_translated_m2sPipe_translated_rValid;
  reg        [15:0]   io_input_translated_m2sPipe_translated_m2sPipe_translated_rData;
  wire                when_Stream_l477_2;

  assign _zz_io_input_translated_payload_largeExp_1 = {2'd0, _zz_io_input_translated_payload_largeExp};
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign = io_input_translated_m2sPipe_payload_expDiff[3:0];
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2 = (io_input_translated_m2sPipe_payload_smallSig11 <<< _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2_1);
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2_1 = (4'b1011 - _zz_io_input_translated_m2sPipe_translated_payload_resultSign);
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3 = (_zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_1 + _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_2);
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_1 = {1'd0, io_input_translated_m2sPipe_payload_largeSig11};
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_2 = {1'd0, _zz_io_input_translated_m2sPipe_translated_payload_resultSign_2};
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_3 = (_zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_4 - _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_5);
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_4 = {1'd0, io_input_translated_m2sPipe_payload_largeSig11};
  assign _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_5 = {1'd0, _zz_io_input_translated_m2sPipe_translated_payload_resultSign_2};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_1 = ($signed(io_input_translated_m2sPipe_payload_largeExp) + $signed(_zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_2));
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_2 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_3;
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_4 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp;
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_3 = {9'd0, _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_4};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_5 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_6;
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_6 = {5'd0, _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_45};
  assign _zz__zz_when_Bf16Arithmetic_l96_1 = io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig[10 : 3];
  assign _zz__zz_when_Bf16Arithmetic_l96 = {1'd0, _zz__zz_when_Bf16Arithmetic_l96_1};
  assign _zz__zz_when_Bf16Arithmetic_l96_3 = (io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig[2] && ((io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig[1] || io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig[0]) || io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig[3]));
  assign _zz__zz_when_Bf16Arithmetic_l96_2 = {8'd0, _zz__zz_when_Bf16Arithmetic_l96_3};
  assign _zz__zz_when_Bf16Arithmetic_l96_2_1 = _zz__zz_when_Bf16Arithmetic_l96_2_2;
  assign _zz__zz_when_Bf16Arithmetic_l96_2_3 = _zz_when_Bf16Arithmetic_l96_1;
  assign _zz__zz_when_Bf16Arithmetic_l96_2_2 = {9'd0, _zz__zz_when_Bf16Arithmetic_l96_2_3};
  assign _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1 = _zz_when_Bf16Arithmetic_l96_2;
  assign _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1 = _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1[7:0];
  assign _zz_io_input_translated_payload_aSign = ((io_input_payload_a[14 : 7] == 8'h0) ? {io_input_payload_a[15],15'h0} : io_input_payload_a);
  assign _zz_io_input_translated_payload_bSign = ((io_input_payload_b[14 : 7] == 8'h0) ? {io_input_payload_b[15],15'h0} : io_input_payload_b);
  assign _zz_io_input_translated_payload_aSign_1 = _zz_io_input_translated_payload_aSign[15];
  assign _zz_io_input_translated_payload_bSign_1 = _zz_io_input_translated_payload_bSign[15];
  assign _zz_io_input_translated_payload_specialInf = ((&_zz_io_input_translated_payload_aSign[14 : 7]) && (_zz_io_input_translated_payload_aSign[6 : 0] == 7'h0));
  assign _zz_io_input_translated_payload_specialInf_1 = ((&_zz_io_input_translated_payload_bSign[14 : 7]) && (_zz_io_input_translated_payload_bSign[6 : 0] == 7'h0));
  assign _zz_io_input_translated_payload_specialInf_2 = ((&_zz_io_input_translated_payload_aSign[14 : 7]) && (_zz_io_input_translated_payload_aSign[6 : 0] != 7'h0));
  assign _zz_io_input_translated_payload_specialInf_3 = ((&_zz_io_input_translated_payload_bSign[14 : 7]) && (_zz_io_input_translated_payload_bSign[6 : 0] != 7'h0));
  assign _zz_io_input_translated_payload_specialInf_4 = ((_zz_io_input_translated_payload_specialInf && _zz_io_input_translated_payload_specialInf_1) && (_zz_io_input_translated_payload_aSign_1 != _zz_io_input_translated_payload_bSign_1));
  assign _zz_io_input_translated_payload_largeSign = (_zz_io_input_translated_payload_aSign[14 : 0] < _zz_io_input_translated_payload_bSign[14 : 0]);
  assign _zz_io_input_translated_payload_largeSign_1 = (_zz_io_input_translated_payload_largeSign ? _zz_io_input_translated_payload_bSign : _zz_io_input_translated_payload_aSign);
  assign _zz_io_input_translated_payload_expDiff = (_zz_io_input_translated_payload_largeSign ? _zz_io_input_translated_payload_aSign : _zz_io_input_translated_payload_bSign);
  assign _zz_io_input_translated_payload_largeExp = _zz_io_input_translated_payload_largeSign_1[14 : 7];
  assign io_input_translated_valid = io_input_valid;
  assign io_input_ready = io_input_translated_ready;
  assign io_input_translated_payload_aSign = _zz_io_input_translated_payload_aSign_1;
  assign io_input_translated_payload_bSign = _zz_io_input_translated_payload_bSign_1;
  assign io_input_translated_payload_largeSign = _zz_io_input_translated_payload_largeSign_1[15];
  assign io_input_translated_payload_sameSign = (_zz_io_input_translated_payload_aSign_1 == _zz_io_input_translated_payload_bSign_1);
  assign io_input_translated_payload_largeExp = _zz_io_input_translated_payload_largeExp_1;
  assign io_input_translated_payload_expDiff = (_zz_io_input_translated_payload_largeExp - _zz_io_input_translated_payload_expDiff[14 : 7]);
  assign io_input_translated_payload_largeSig11 = {{(! (_zz_io_input_translated_payload_largeSign_1[14 : 0] == 15'h0)),_zz_io_input_translated_payload_largeSign_1[6 : 0]},3'b000};
  assign io_input_translated_payload_smallSig11 = {{(! (_zz_io_input_translated_payload_expDiff[14 : 0] == 15'h0)),_zz_io_input_translated_payload_expDiff[6 : 0]},3'b000};
  assign io_input_translated_payload_specialInf = ((((_zz_io_input_translated_payload_specialInf || _zz_io_input_translated_payload_specialInf_1) && (! _zz_io_input_translated_payload_specialInf_4)) && (! _zz_io_input_translated_payload_specialInf_2)) && (! _zz_io_input_translated_payload_specialInf_3));
  assign io_input_translated_payload_specialInfSign = (_zz_io_input_translated_payload_specialInf ? _zz_io_input_translated_payload_aSign_1 : _zz_io_input_translated_payload_bSign_1);
  assign io_input_translated_payload_specialNaN = ((_zz_io_input_translated_payload_specialInf_2 || _zz_io_input_translated_payload_specialInf_3) || _zz_io_input_translated_payload_specialInf_4);
  always @(*) begin
    io_input_translated_ready = io_input_translated_m2sPipe_ready;
    if(when_Stream_l477) begin
      io_input_translated_ready = 1'b1;
    end
  end

  assign when_Stream_l477 = (! io_input_translated_m2sPipe_valid);
  assign io_input_translated_m2sPipe_valid = io_input_translated_rValid;
  assign io_input_translated_m2sPipe_payload_aSign = io_input_translated_rData_aSign;
  assign io_input_translated_m2sPipe_payload_bSign = io_input_translated_rData_bSign;
  assign io_input_translated_m2sPipe_payload_largeSign = io_input_translated_rData_largeSign;
  assign io_input_translated_m2sPipe_payload_sameSign = io_input_translated_rData_sameSign;
  assign io_input_translated_m2sPipe_payload_largeExp = io_input_translated_rData_largeExp;
  assign io_input_translated_m2sPipe_payload_expDiff = io_input_translated_rData_expDiff;
  assign io_input_translated_m2sPipe_payload_largeSig11 = io_input_translated_rData_largeSig11;
  assign io_input_translated_m2sPipe_payload_smallSig11 = io_input_translated_rData_smallSig11;
  assign io_input_translated_m2sPipe_payload_specialInf = io_input_translated_rData_specialInf;
  assign io_input_translated_m2sPipe_payload_specialInfSign = io_input_translated_rData_specialInfSign;
  assign io_input_translated_m2sPipe_payload_specialNaN = io_input_translated_rData_specialNaN;
  assign _zz_io_input_translated_m2sPipe_translated_payload_resultSign = ((8'h0b <= io_input_translated_m2sPipe_payload_expDiff) ? 4'b1011 : _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign);
  assign _zz_io_input_translated_m2sPipe_translated_payload_resultSign_1 = (io_input_translated_m2sPipe_payload_smallSig11 >>> _zz_io_input_translated_m2sPipe_translated_payload_resultSign);
  assign _zz_io_input_translated_m2sPipe_translated_payload_resultSign_2 = {_zz_io_input_translated_m2sPipe_translated_payload_resultSign_1[10 : 1],((|_zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_2) || _zz_io_input_translated_m2sPipe_translated_payload_resultSign_1[0])};
  assign _zz_io_input_translated_m2sPipe_translated_payload_resultSign_3 = (io_input_translated_m2sPipe_payload_sameSign ? _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3 : _zz__zz_io_input_translated_m2sPipe_translated_payload_resultSign_3_3);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedExp = _zz_io_input_translated_m2sPipe_translated_payload_resultSign_3[11];
  assign _zz_io_input_translated_m2sPipe_translated_payload_resultSign_4 = (_zz_io_input_translated_m2sPipe_translated_payload_normalizedExp ? {_zz_io_input_translated_m2sPipe_translated_payload_resultSign_3[11 : 2],(_zz_io_input_translated_m2sPipe_translated_payload_resultSign_3[1] || _zz_io_input_translated_m2sPipe_translated_payload_resultSign_3[0])} : _zz_io_input_translated_m2sPipe_translated_payload_resultSign_3[10 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig = {5'h0,_zz_io_input_translated_m2sPipe_translated_payload_resultSign_4};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_1 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig[15 : 8];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_2 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_1[7 : 4];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_3 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_2[3 : 2];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_4 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_3[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_5 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_3[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_6 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_4[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_5[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_4[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_5[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_7 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_2[1 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_8 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_7[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_9 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_7[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_10 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_8[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_9[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_8[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_9[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_11 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_6[1] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_10[1]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_6[1]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_6[0 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_10[1]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_10[0 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_12 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_1[3 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_13 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_12[3 : 2];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_14 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_13[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_15 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_13[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_16 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_14[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_15[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_14[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_15[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_17 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_12[1 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_18 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_17[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_19 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_17[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_20 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_18[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_19[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_18[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_19[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_21 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_16[1] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_20[1]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_16[1]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_16[0 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_20[1]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_20[0 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_22 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_11[2] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_21[2]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_11[2]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_11[1 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_21[2]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_21[1 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_23 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig[7 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_24 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_23[7 : 4];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_25 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_24[3 : 2];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_26 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_25[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_27 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_25[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_28 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_26[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_27[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_26[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_27[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_29 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_24[1 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_30 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_29[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_31 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_29[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_32 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_30[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_31[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_30[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_31[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_33 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_28[1] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_32[1]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_28[1]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_28[0 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_32[1]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_32[0 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_34 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_23[3 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_35 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_34[3 : 2];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_36 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_35[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_37 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_35[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_38 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_36[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_37[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_36[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_37[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_39 = _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_34[1 : 0];
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_40 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_39[1 : 1]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_41 = (~ _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_39[0 : 0]);
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_42 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_40[0] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_41[0]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_40[0]) ? 1'b0 : (! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_41[0]))};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_43 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_38[1] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_42[1]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_38[1]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_38[0 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_42[1]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_42[0 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_44 = {(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_33[2] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_43[2]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_33[2]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_33[1 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_43[2]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_43[1 : 0]})};
  assign _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_45 = ({(_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_22[3] && _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_44[3]),((! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_22[3]) ? {1'b0,_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_22[2 : 0]} : {(! _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_44[3]),_zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_44[2 : 0]})} - 5'h05);
  assign io_input_translated_m2sPipe_translated_valid = io_input_translated_m2sPipe_valid;
  assign io_input_translated_m2sPipe_ready = io_input_translated_m2sPipe_translated_ready;
  assign io_input_translated_m2sPipe_translated_payload_resultSign = ((_zz_io_input_translated_m2sPipe_translated_payload_resultSign_4 == 11'h0) ? (io_input_translated_m2sPipe_payload_aSign && io_input_translated_m2sPipe_payload_bSign) : io_input_translated_m2sPipe_payload_largeSign);
  assign io_input_translated_m2sPipe_translated_payload_normalizedSig = (_zz_io_input_translated_m2sPipe_translated_payload_resultSign_4 <<< _zz_io_input_translated_m2sPipe_translated_payload_normalizedSig_45);
  assign io_input_translated_m2sPipe_translated_payload_normalizedExp = ($signed(_zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_1) - $signed(_zz_io_input_translated_m2sPipe_translated_payload_normalizedExp_5));
  assign io_input_translated_m2sPipe_translated_payload_specialInf = io_input_translated_m2sPipe_payload_specialInf;
  assign io_input_translated_m2sPipe_translated_payload_specialInfSign = io_input_translated_m2sPipe_payload_specialInfSign;
  assign io_input_translated_m2sPipe_translated_payload_specialNaN = io_input_translated_m2sPipe_payload_specialNaN;
  always @(*) begin
    io_input_translated_m2sPipe_translated_ready = io_input_translated_m2sPipe_translated_m2sPipe_ready;
    if(when_Stream_l477_1) begin
      io_input_translated_m2sPipe_translated_ready = 1'b1;
    end
  end

  assign when_Stream_l477_1 = (! io_input_translated_m2sPipe_translated_m2sPipe_valid);
  assign io_input_translated_m2sPipe_translated_m2sPipe_valid = io_input_translated_m2sPipe_translated_rValid;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign = io_input_translated_m2sPipe_translated_rData_resultSign;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedSig = io_input_translated_m2sPipe_translated_rData_normalizedSig;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedExp = io_input_translated_m2sPipe_translated_rData_normalizedExp;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf = io_input_translated_m2sPipe_translated_rData_specialInf;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInfSign = io_input_translated_m2sPipe_translated_rData_specialInfSign;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialNaN = io_input_translated_m2sPipe_translated_rData_specialNaN;
  assign _zz_when_Bf16Arithmetic_l96 = (_zz__zz_when_Bf16Arithmetic_l96 + _zz__zz_when_Bf16Arithmetic_l96_2);
  assign _zz_when_Bf16Arithmetic_l96_1 = _zz_when_Bf16Arithmetic_l96[8];
  assign _zz_when_Bf16Arithmetic_l96_2 = ($signed(io_input_translated_m2sPipe_translated_m2sPipe_payload_normalizedExp) + $signed(_zz__zz_when_Bf16Arithmetic_l96_2_1));
  assign _zz_when_Bf16Arithmetic_l96_3 = (_zz_when_Bf16Arithmetic_l96_1 ? _zz_when_Bf16Arithmetic_l96[8 : 1] : _zz_when_Bf16Arithmetic_l96[7 : 0]);
  always @(*) begin
    _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1 = {{io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign,_zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1},_zz_when_Bf16Arithmetic_l96_3[6 : 0]};
    if(when_Bf16Arithmetic_l96) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1 = {io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign,15'h0};
    end
    if(when_Bf16Arithmetic_l99) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1 = {io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign,15'h7f80};
    end
  end

  assign when_Bf16Arithmetic_l96 = ((! _zz_when_Bf16Arithmetic_l96_3[7]) || ($signed(_zz_when_Bf16Arithmetic_l96_2) <= $signed(10'h0)));
  assign when_Bf16Arithmetic_l99 = ($signed(10'h0ff) <= $signed(_zz_when_Bf16Arithmetic_l96_2));
  always @(*) begin
    _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1;
    if(io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = {io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInfSign,15'h7f80};
    end
    if(io_input_translated_m2sPipe_translated_m2sPipe_payload_specialNaN) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = 16'h7fc0;
    end
  end

  assign io_input_translated_m2sPipe_translated_m2sPipe_translated_valid = io_input_translated_m2sPipe_translated_m2sPipe_valid;
  assign io_input_translated_m2sPipe_translated_m2sPipe_ready = io_input_translated_m2sPipe_translated_m2sPipe_translated_ready;
  assign io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload;
  always @(*) begin
    io_input_translated_m2sPipe_translated_m2sPipe_translated_ready = io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_ready;
    if(when_Stream_l477_2) begin
      io_input_translated_m2sPipe_translated_m2sPipe_translated_ready = 1'b1;
    end
  end

  assign when_Stream_l477_2 = (! io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_valid);
  assign io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_valid = io_input_translated_m2sPipe_translated_m2sPipe_translated_rValid;
  assign io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_payload = io_input_translated_m2sPipe_translated_m2sPipe_translated_rData;
  assign io_output_valid = io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_valid;
  assign io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_ready = io_output_ready;
  assign io_output_payload = io_input_translated_m2sPipe_translated_m2sPipe_translated_m2sPipe_payload;
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      io_input_translated_rValid <= 1'b0;
      io_input_translated_m2sPipe_translated_rValid <= 1'b0;
      io_input_translated_m2sPipe_translated_m2sPipe_translated_rValid <= 1'b0;
    end else begin
      if(io_input_translated_ready) begin
        io_input_translated_rValid <= io_input_translated_valid;
      end
      if(io_input_translated_m2sPipe_translated_ready) begin
        io_input_translated_m2sPipe_translated_rValid <= io_input_translated_m2sPipe_translated_valid;
      end
      if(io_input_translated_m2sPipe_translated_m2sPipe_translated_ready) begin
        io_input_translated_m2sPipe_translated_m2sPipe_translated_rValid <= io_input_translated_m2sPipe_translated_m2sPipe_translated_valid;
      end
    end
  end

  always @(posedge clk) begin
    if(io_input_translated_ready) begin
      io_input_translated_rData_aSign <= io_input_translated_payload_aSign;
      io_input_translated_rData_bSign <= io_input_translated_payload_bSign;
      io_input_translated_rData_largeSign <= io_input_translated_payload_largeSign;
      io_input_translated_rData_sameSign <= io_input_translated_payload_sameSign;
      io_input_translated_rData_largeExp <= io_input_translated_payload_largeExp;
      io_input_translated_rData_expDiff <= io_input_translated_payload_expDiff;
      io_input_translated_rData_largeSig11 <= io_input_translated_payload_largeSig11;
      io_input_translated_rData_smallSig11 <= io_input_translated_payload_smallSig11;
      io_input_translated_rData_specialInf <= io_input_translated_payload_specialInf;
      io_input_translated_rData_specialInfSign <= io_input_translated_payload_specialInfSign;
      io_input_translated_rData_specialNaN <= io_input_translated_payload_specialNaN;
    end
    if(io_input_translated_m2sPipe_translated_ready) begin
      io_input_translated_m2sPipe_translated_rData_resultSign <= io_input_translated_m2sPipe_translated_payload_resultSign;
      io_input_translated_m2sPipe_translated_rData_normalizedSig <= io_input_translated_m2sPipe_translated_payload_normalizedSig;
      io_input_translated_m2sPipe_translated_rData_normalizedExp <= io_input_translated_m2sPipe_translated_payload_normalizedExp;
      io_input_translated_m2sPipe_translated_rData_specialInf <= io_input_translated_m2sPipe_translated_payload_specialInf;
      io_input_translated_m2sPipe_translated_rData_specialInfSign <= io_input_translated_m2sPipe_translated_payload_specialInfSign;
      io_input_translated_m2sPipe_translated_rData_specialNaN <= io_input_translated_m2sPipe_translated_payload_specialNaN;
    end
    if(io_input_translated_m2sPipe_translated_m2sPipe_translated_ready) begin
      io_input_translated_m2sPipe_translated_m2sPipe_translated_rData <= io_input_translated_m2sPipe_translated_m2sPipe_translated_payload;
    end
  end


endmodule
