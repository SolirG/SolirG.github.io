// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : MultiplyLane

`timescale 1ns/1ps

module MultiplyLane (
  input  wire          io_input_valid,
  output wire          io_input_ready,
  input  wire [31:0]   io_input_payload_element_row,
  input  wire [31:0]   io_input_payload_element_col,
  input  wire [15:0]   io_input_payload_element_value,
  input  wire [15:0]   io_input_payload_element_task,
  input  wire          io_input_payload_element_last,
  input  wire [15:0]   io_input_payload_scalarA,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [31:0]   io_output_payload_row,
  output wire [31:0]   io_output_payload_col,
  output wire [15:0]   io_output_payload_value,
  output wire [15:0]   io_output_payload_task,
  output wire          io_output_payload_last,
  output wire          io_busy,
  input  wire          clk,
  input  wire          reset
);

  wire                multiplier_io_input_valid;
  wire                multiplier_io_output_ready;
  wire                multiplier_io_input_ready;
  wire                multiplier_io_output_valid;
  wire       [15:0]   multiplier_io_output_payload;
  wire                metaEntry_valid;
  reg                 metaEntry_ready;
  wire       [31:0]   metaEntry_payload_row;
  wire       [31:0]   metaEntry_payload_col;
  wire       [15:0]   metaEntry_payload_value;
  wire       [15:0]   metaEntry_payload_task;
  wire                metaEntry_payload_last;
  wire                metaEntry_m2sPipe_valid;
  reg                 metaEntry_m2sPipe_ready;
  wire       [31:0]   metaEntry_m2sPipe_payload_row;
  wire       [31:0]   metaEntry_m2sPipe_payload_col;
  wire       [15:0]   metaEntry_m2sPipe_payload_value;
  wire       [15:0]   metaEntry_m2sPipe_payload_task;
  wire                metaEntry_m2sPipe_payload_last;
  reg                 metaEntry_rValid;
  reg        [31:0]   metaEntry_rData_row;
  reg        [31:0]   metaEntry_rData_col;
  reg        [15:0]   metaEntry_rData_value;
  reg        [15:0]   metaEntry_rData_task;
  reg                 metaEntry_rData_last;
  wire                when_Stream_l477;
  wire                metaEntry_m2sPipe_m2sPipe_valid;
  reg                 metaEntry_m2sPipe_m2sPipe_ready;
  wire       [31:0]   metaEntry_m2sPipe_m2sPipe_payload_row;
  wire       [31:0]   metaEntry_m2sPipe_m2sPipe_payload_col;
  wire       [15:0]   metaEntry_m2sPipe_m2sPipe_payload_value;
  wire       [15:0]   metaEntry_m2sPipe_m2sPipe_payload_task;
  wire                metaEntry_m2sPipe_m2sPipe_payload_last;
  reg                 metaEntry_m2sPipe_rValid;
  reg        [31:0]   metaEntry_m2sPipe_rData_row;
  reg        [31:0]   metaEntry_m2sPipe_rData_col;
  reg        [15:0]   metaEntry_m2sPipe_rData_value;
  reg        [15:0]   metaEntry_m2sPipe_rData_task;
  reg                 metaEntry_m2sPipe_rData_last;
  wire                when_Stream_l477_1;
  wire                metaEntry_m2sPipe_m2sPipe_m2sPipe_valid;
  wire                metaEntry_m2sPipe_m2sPipe_m2sPipe_ready;
  wire       [31:0]   metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_row;
  wire       [31:0]   metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_col;
  wire       [15:0]   metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_value;
  wire       [15:0]   metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_task;
  wire                metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_last;
  reg                 metaEntry_m2sPipe_m2sPipe_rValid;
  reg        [31:0]   metaEntry_m2sPipe_m2sPipe_rData_row;
  reg        [31:0]   metaEntry_m2sPipe_m2sPipe_rData_col;
  reg        [15:0]   metaEntry_m2sPipe_m2sPipe_rData_value;
  reg        [15:0]   metaEntry_m2sPipe_m2sPipe_rData_task;
  reg                 metaEntry_m2sPipe_m2sPipe_rData_last;
  wire                when_Stream_l477_2;
  reg        [1:0]    inFlightReg;
  wire                io_input_fire;
  wire                io_output_fire;
  wire                when_MultiplyLane_l65;
  wire                when_MultiplyLane_l67;

  Bf16Mul multiplier (
    .io_input_valid     (multiplier_io_input_valid           ), //i
    .io_input_ready     (multiplier_io_input_ready           ), //o
    .io_input_payload_a (io_input_payload_scalarA[15:0]      ), //i
    .io_input_payload_b (io_input_payload_element_value[15:0]), //i
    .io_output_valid    (multiplier_io_output_valid          ), //o
    .io_output_ready    (multiplier_io_output_ready          ), //i
    .io_output_payload  (multiplier_io_output_payload[15:0]  ), //o
    .clk                (clk                                 ), //i
    .reset              (reset                               )  //i
  );
  assign metaEntry_payload_row = io_input_payload_element_row;
  assign metaEntry_payload_col = io_input_payload_element_col;
  assign metaEntry_payload_value = io_input_payload_element_value;
  assign metaEntry_payload_task = io_input_payload_element_task;
  assign metaEntry_payload_last = io_input_payload_element_last;
  assign multiplier_io_input_valid = (io_input_valid && metaEntry_ready);
  assign metaEntry_valid = (io_input_valid && multiplier_io_input_ready);
  assign io_input_ready = (multiplier_io_input_ready && metaEntry_ready);
  always @(*) begin
    metaEntry_ready = metaEntry_m2sPipe_ready;
    if(when_Stream_l477) begin
      metaEntry_ready = 1'b1;
    end
  end

  assign when_Stream_l477 = (! metaEntry_m2sPipe_valid);
  assign metaEntry_m2sPipe_valid = metaEntry_rValid;
  assign metaEntry_m2sPipe_payload_row = metaEntry_rData_row;
  assign metaEntry_m2sPipe_payload_col = metaEntry_rData_col;
  assign metaEntry_m2sPipe_payload_value = metaEntry_rData_value;
  assign metaEntry_m2sPipe_payload_task = metaEntry_rData_task;
  assign metaEntry_m2sPipe_payload_last = metaEntry_rData_last;
  always @(*) begin
    metaEntry_m2sPipe_ready = metaEntry_m2sPipe_m2sPipe_ready;
    if(when_Stream_l477_1) begin
      metaEntry_m2sPipe_ready = 1'b1;
    end
  end

  assign when_Stream_l477_1 = (! metaEntry_m2sPipe_m2sPipe_valid);
  assign metaEntry_m2sPipe_m2sPipe_valid = metaEntry_m2sPipe_rValid;
  assign metaEntry_m2sPipe_m2sPipe_payload_row = metaEntry_m2sPipe_rData_row;
  assign metaEntry_m2sPipe_m2sPipe_payload_col = metaEntry_m2sPipe_rData_col;
  assign metaEntry_m2sPipe_m2sPipe_payload_value = metaEntry_m2sPipe_rData_value;
  assign metaEntry_m2sPipe_m2sPipe_payload_task = metaEntry_m2sPipe_rData_task;
  assign metaEntry_m2sPipe_m2sPipe_payload_last = metaEntry_m2sPipe_rData_last;
  always @(*) begin
    metaEntry_m2sPipe_m2sPipe_ready = metaEntry_m2sPipe_m2sPipe_m2sPipe_ready;
    if(when_Stream_l477_2) begin
      metaEntry_m2sPipe_m2sPipe_ready = 1'b1;
    end
  end

  assign when_Stream_l477_2 = (! metaEntry_m2sPipe_m2sPipe_m2sPipe_valid);
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_valid = metaEntry_m2sPipe_m2sPipe_rValid;
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_row = metaEntry_m2sPipe_m2sPipe_rData_row;
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_col = metaEntry_m2sPipe_m2sPipe_rData_col;
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_value = metaEntry_m2sPipe_m2sPipe_rData_value;
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_task = metaEntry_m2sPipe_m2sPipe_rData_task;
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_last = metaEntry_m2sPipe_m2sPipe_rData_last;
  assign io_output_valid = (multiplier_io_output_valid && metaEntry_m2sPipe_m2sPipe_m2sPipe_valid);
  assign io_output_payload_row = metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_row;
  assign io_output_payload_col = metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_col;
  assign io_output_payload_task = metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_task;
  assign io_output_payload_last = metaEntry_m2sPipe_m2sPipe_m2sPipe_payload_last;
  assign io_output_payload_value = multiplier_io_output_payload;
  assign multiplier_io_output_ready = (io_output_ready && metaEntry_m2sPipe_m2sPipe_m2sPipe_valid);
  assign metaEntry_m2sPipe_m2sPipe_m2sPipe_ready = (io_output_ready && multiplier_io_output_valid);
  assign io_input_fire = (io_input_valid && io_input_ready);
  assign io_output_fire = (io_output_valid && io_output_ready);
  assign when_MultiplyLane_l65 = (io_input_fire && (! io_output_fire));
  assign when_MultiplyLane_l67 = ((! io_input_fire) && io_output_fire);
  assign io_busy = (inFlightReg != 2'b00);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      metaEntry_rValid <= 1'b0;
      metaEntry_m2sPipe_rValid <= 1'b0;
      metaEntry_m2sPipe_m2sPipe_rValid <= 1'b0;
      inFlightReg <= 2'b00;
    end else begin
      if(metaEntry_ready) begin
        metaEntry_rValid <= metaEntry_valid;
      end
      if(metaEntry_m2sPipe_ready) begin
        metaEntry_m2sPipe_rValid <= metaEntry_m2sPipe_valid;
      end
      if(metaEntry_m2sPipe_m2sPipe_ready) begin
        metaEntry_m2sPipe_m2sPipe_rValid <= metaEntry_m2sPipe_m2sPipe_valid;
      end
      if(when_MultiplyLane_l65) begin
        inFlightReg <= (inFlightReg + 2'b01);
      end else begin
        if(when_MultiplyLane_l67) begin
          inFlightReg <= (inFlightReg - 2'b01);
        end
      end
    end
  end

  always @(posedge clk) begin
    if(metaEntry_ready) begin
      metaEntry_rData_row <= metaEntry_payload_row;
      metaEntry_rData_col <= metaEntry_payload_col;
      metaEntry_rData_value <= metaEntry_payload_value;
      metaEntry_rData_task <= metaEntry_payload_task;
      metaEntry_rData_last <= metaEntry_payload_last;
    end
    if(metaEntry_m2sPipe_ready) begin
      metaEntry_m2sPipe_rData_row <= metaEntry_m2sPipe_payload_row;
      metaEntry_m2sPipe_rData_col <= metaEntry_m2sPipe_payload_col;
      metaEntry_m2sPipe_rData_value <= metaEntry_m2sPipe_payload_value;
      metaEntry_m2sPipe_rData_task <= metaEntry_m2sPipe_payload_task;
      metaEntry_m2sPipe_rData_last <= metaEntry_m2sPipe_payload_last;
    end
    if(metaEntry_m2sPipe_m2sPipe_ready) begin
      metaEntry_m2sPipe_m2sPipe_rData_row <= metaEntry_m2sPipe_m2sPipe_payload_row;
      metaEntry_m2sPipe_m2sPipe_rData_col <= metaEntry_m2sPipe_m2sPipe_payload_col;
      metaEntry_m2sPipe_m2sPipe_rData_value <= metaEntry_m2sPipe_m2sPipe_payload_value;
      metaEntry_m2sPipe_m2sPipe_rData_task <= metaEntry_m2sPipe_m2sPipe_payload_task;
      metaEntry_m2sPipe_m2sPipe_rData_last <= metaEntry_m2sPipe_m2sPipe_payload_last;
    end
  end


endmodule

module Bf16Mul (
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

  wire       [9:0]    _zz_io_input_translated_payload_biasedExpBase;
  wire       [9:0]    _zz_io_input_translated_payload_biasedExpBase_1;
  wire       [9:0]    _zz_io_input_translated_payload_biasedExpBase_2;
  wire       [9:0]    _zz_io_input_translated_payload_biasedExpBase_3;
  wire       [9:0]    _zz_io_input_translated_payload_biasedExpBase_4;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp;
  wire       [9:0]    _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_1;
  wire       [0:0]    _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_2;
  wire       [8:0]    _zz__zz_when_Bf16Arithmetic_l96;
  wire       [7:0]    _zz__zz_when_Bf16Arithmetic_l96_1;
  wire       [8:0]    _zz__zz_when_Bf16Arithmetic_l96_2;
  wire       [0:0]    _zz__zz_when_Bf16Arithmetic_l96_3;
  wire       [9:0]    _zz__zz_when_Bf16Arithmetic_l96_2_1;
  wire       [9:0]    _zz__zz_when_Bf16Arithmetic_l96_2_2;
  wire       [0:0]    _zz__zz_when_Bf16Arithmetic_l96_2_3;
  wire       [7:0]    _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1;
  wire       [9:0]    _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1;
  wire       [15:0]   _zz_io_input_translated_payload_resultSign;
  wire       [15:0]   _zz_io_input_translated_payload_resultSign_1;
  wire       [7:0]    _zz_io_input_translated_payload_sigA;
  wire       [7:0]    _zz_io_input_translated_payload_sigB;
  wire                _zz_io_input_translated_payload_specialZero;
  wire                _zz_io_input_translated_payload_specialZero_1;
  wire                _zz_io_input_translated_payload_specialInf;
  wire                _zz_io_input_translated_payload_specialInf_1;
  wire                _zz_io_input_translated_payload_specialZero_2;
  wire                io_input_translated_valid;
  reg                 io_input_translated_ready;
  wire                io_input_translated_payload_resultSign;
  wire       [7:0]    io_input_translated_payload_sigA;
  wire       [7:0]    io_input_translated_payload_sigB;
  wire       [9:0]    io_input_translated_payload_biasedExpBase;
  wire                io_input_translated_payload_specialZero;
  wire                io_input_translated_payload_specialInf;
  wire                io_input_translated_payload_specialNaN;
  wire                io_input_translated_m2sPipe_valid;
  wire                io_input_translated_m2sPipe_ready;
  wire                io_input_translated_m2sPipe_payload_resultSign;
  wire       [7:0]    io_input_translated_m2sPipe_payload_sigA;
  wire       [7:0]    io_input_translated_m2sPipe_payload_sigB;
  wire       [9:0]    io_input_translated_m2sPipe_payload_biasedExpBase;
  wire                io_input_translated_m2sPipe_payload_specialZero;
  wire                io_input_translated_m2sPipe_payload_specialInf;
  wire                io_input_translated_m2sPipe_payload_specialNaN;
  reg                 io_input_translated_rValid;
  reg                 io_input_translated_rData_resultSign;
  reg        [7:0]    io_input_translated_rData_sigA;
  reg        [7:0]    io_input_translated_rData_sigB;
  reg        [9:0]    io_input_translated_rData_biasedExpBase;
  reg                 io_input_translated_rData_specialZero;
  reg                 io_input_translated_rData_specialInf;
  reg                 io_input_translated_rData_specialNaN;
  wire                when_Stream_l477;
  wire       [15:0]   _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig;
  wire                _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig_1;
  wire                io_input_translated_m2sPipe_translated_valid;
  reg                 io_input_translated_m2sPipe_translated_ready;
  wire                io_input_translated_m2sPipe_translated_payload_resultSign;
  wire       [10:0]   io_input_translated_m2sPipe_translated_payload_adjustedSig;
  wire       [9:0]    io_input_translated_m2sPipe_translated_payload_adjustedExp;
  wire                io_input_translated_m2sPipe_translated_payload_specialZero;
  wire                io_input_translated_m2sPipe_translated_payload_specialInf;
  wire                io_input_translated_m2sPipe_translated_payload_specialNaN;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_valid;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_ready;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign;
  wire       [10:0]   io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig;
  wire       [9:0]    io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedExp;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialZero;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf;
  wire                io_input_translated_m2sPipe_translated_m2sPipe_payload_specialNaN;
  reg                 io_input_translated_m2sPipe_translated_rValid;
  reg                 io_input_translated_m2sPipe_translated_rData_resultSign;
  reg        [10:0]   io_input_translated_m2sPipe_translated_rData_adjustedSig;
  reg        [9:0]    io_input_translated_m2sPipe_translated_rData_adjustedExp;
  reg                 io_input_translated_m2sPipe_translated_rData_specialZero;
  reg                 io_input_translated_m2sPipe_translated_rData_specialInf;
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

  assign _zz_io_input_translated_payload_biasedExpBase = ($signed(_zz_io_input_translated_payload_biasedExpBase_1) + $signed(_zz_io_input_translated_payload_biasedExpBase_3));
  assign _zz_io_input_translated_payload_biasedExpBase_1 = _zz_io_input_translated_payload_biasedExpBase_2;
  assign _zz_io_input_translated_payload_biasedExpBase_2 = {2'd0, _zz_io_input_translated_payload_sigA};
  assign _zz_io_input_translated_payload_biasedExpBase_3 = _zz_io_input_translated_payload_biasedExpBase_4;
  assign _zz_io_input_translated_payload_biasedExpBase_4 = {2'd0, _zz_io_input_translated_payload_sigB};
  assign _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp = _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_1;
  assign _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_2 = _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig_1;
  assign _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_1 = {9'd0, _zz_io_input_translated_m2sPipe_translated_payload_adjustedExp_2};
  assign _zz__zz_when_Bf16Arithmetic_l96_1 = io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig[10 : 3];
  assign _zz__zz_when_Bf16Arithmetic_l96 = {1'd0, _zz__zz_when_Bf16Arithmetic_l96_1};
  assign _zz__zz_when_Bf16Arithmetic_l96_3 = (io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig[2] && ((io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig[1] || io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig[0]) || io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig[3]));
  assign _zz__zz_when_Bf16Arithmetic_l96_2 = {8'd0, _zz__zz_when_Bf16Arithmetic_l96_3};
  assign _zz__zz_when_Bf16Arithmetic_l96_2_1 = _zz__zz_when_Bf16Arithmetic_l96_2_2;
  assign _zz__zz_when_Bf16Arithmetic_l96_2_3 = _zz_when_Bf16Arithmetic_l96_1;
  assign _zz__zz_when_Bf16Arithmetic_l96_2_2 = {9'd0, _zz__zz_when_Bf16Arithmetic_l96_2_3};
  assign _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1 = _zz_when_Bf16Arithmetic_l96_2;
  assign _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1 = _zz__zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload_1_1[7:0];
  assign _zz_io_input_translated_payload_resultSign = ((io_input_payload_a[14 : 7] == 8'h0) ? {io_input_payload_a[15],15'h0} : io_input_payload_a);
  assign _zz_io_input_translated_payload_resultSign_1 = ((io_input_payload_b[14 : 7] == 8'h0) ? {io_input_payload_b[15],15'h0} : io_input_payload_b);
  assign _zz_io_input_translated_payload_sigA = _zz_io_input_translated_payload_resultSign[14 : 7];
  assign _zz_io_input_translated_payload_sigB = _zz_io_input_translated_payload_resultSign_1[14 : 7];
  assign _zz_io_input_translated_payload_specialZero = (_zz_io_input_translated_payload_resultSign[14 : 0] == 15'h0);
  assign _zz_io_input_translated_payload_specialZero_1 = (_zz_io_input_translated_payload_resultSign_1[14 : 0] == 15'h0);
  assign _zz_io_input_translated_payload_specialInf = ((&_zz_io_input_translated_payload_resultSign[14 : 7]) && (_zz_io_input_translated_payload_resultSign[6 : 0] == 7'h0));
  assign _zz_io_input_translated_payload_specialInf_1 = ((&_zz_io_input_translated_payload_resultSign_1[14 : 7]) && (_zz_io_input_translated_payload_resultSign_1[6 : 0] == 7'h0));
  assign _zz_io_input_translated_payload_specialZero_2 = ((((&_zz_io_input_translated_payload_resultSign[14 : 7]) && (_zz_io_input_translated_payload_resultSign[6 : 0] != 7'h0)) || ((&_zz_io_input_translated_payload_resultSign_1[14 : 7]) && (_zz_io_input_translated_payload_resultSign_1[6 : 0] != 7'h0))) || ((_zz_io_input_translated_payload_specialZero && _zz_io_input_translated_payload_specialInf_1) || (_zz_io_input_translated_payload_specialZero_1 && _zz_io_input_translated_payload_specialInf)));
  assign io_input_translated_valid = io_input_valid;
  assign io_input_ready = io_input_translated_ready;
  assign io_input_translated_payload_resultSign = (_zz_io_input_translated_payload_resultSign[15] ^ _zz_io_input_translated_payload_resultSign_1[15]);
  assign io_input_translated_payload_sigA = {(_zz_io_input_translated_payload_sigA != 8'h0),_zz_io_input_translated_payload_resultSign[6 : 0]};
  assign io_input_translated_payload_sigB = {(_zz_io_input_translated_payload_sigB != 8'h0),_zz_io_input_translated_payload_resultSign_1[6 : 0]};
  assign io_input_translated_payload_biasedExpBase = ($signed(_zz_io_input_translated_payload_biasedExpBase) - $signed(10'h07f));
  assign io_input_translated_payload_specialZero = ((_zz_io_input_translated_payload_specialZero || _zz_io_input_translated_payload_specialZero_1) && (! _zz_io_input_translated_payload_specialZero_2));
  assign io_input_translated_payload_specialInf = ((_zz_io_input_translated_payload_specialInf || _zz_io_input_translated_payload_specialInf_1) && (! _zz_io_input_translated_payload_specialZero_2));
  assign io_input_translated_payload_specialNaN = _zz_io_input_translated_payload_specialZero_2;
  always @(*) begin
    io_input_translated_ready = io_input_translated_m2sPipe_ready;
    if(when_Stream_l477) begin
      io_input_translated_ready = 1'b1;
    end
  end

  assign when_Stream_l477 = (! io_input_translated_m2sPipe_valid);
  assign io_input_translated_m2sPipe_valid = io_input_translated_rValid;
  assign io_input_translated_m2sPipe_payload_resultSign = io_input_translated_rData_resultSign;
  assign io_input_translated_m2sPipe_payload_sigA = io_input_translated_rData_sigA;
  assign io_input_translated_m2sPipe_payload_sigB = io_input_translated_rData_sigB;
  assign io_input_translated_m2sPipe_payload_biasedExpBase = io_input_translated_rData_biasedExpBase;
  assign io_input_translated_m2sPipe_payload_specialZero = io_input_translated_rData_specialZero;
  assign io_input_translated_m2sPipe_payload_specialInf = io_input_translated_rData_specialInf;
  assign io_input_translated_m2sPipe_payload_specialNaN = io_input_translated_rData_specialNaN;
  assign _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig = (io_input_translated_m2sPipe_payload_sigA * io_input_translated_m2sPipe_payload_sigB);
  assign _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig_1 = _zz_io_input_translated_m2sPipe_translated_payload_adjustedSig[15];
  assign io_input_translated_m2sPipe_translated_valid = io_input_translated_m2sPipe_valid;
  assign io_input_translated_m2sPipe_ready = io_input_translated_m2sPipe_translated_ready;
  assign io_input_translated_m2sPipe_translated_payload_resultSign = io_input_translated_m2sPipe_payload_resultSign;
  assign io_input_translated_m2sPipe_translated_payload_adjustedSig = (_zz_io_input_translated_m2sPipe_translated_payload_adjustedSig_1 ? {_zz_io_input_translated_m2sPipe_translated_payload_adjustedSig[15 : 6],(|_zz_io_input_translated_m2sPipe_translated_payload_adjustedSig[5 : 0])} : {_zz_io_input_translated_m2sPipe_translated_payload_adjustedSig[14 : 5],(|_zz_io_input_translated_m2sPipe_translated_payload_adjustedSig[4 : 0])});
  assign io_input_translated_m2sPipe_translated_payload_adjustedExp = ($signed(io_input_translated_m2sPipe_payload_biasedExpBase) + $signed(_zz_io_input_translated_m2sPipe_translated_payload_adjustedExp));
  assign io_input_translated_m2sPipe_translated_payload_specialZero = io_input_translated_m2sPipe_payload_specialZero;
  assign io_input_translated_m2sPipe_translated_payload_specialInf = io_input_translated_m2sPipe_payload_specialInf;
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
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedSig = io_input_translated_m2sPipe_translated_rData_adjustedSig;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedExp = io_input_translated_m2sPipe_translated_rData_adjustedExp;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialZero = io_input_translated_m2sPipe_translated_rData_specialZero;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf = io_input_translated_m2sPipe_translated_rData_specialInf;
  assign io_input_translated_m2sPipe_translated_m2sPipe_payload_specialNaN = io_input_translated_m2sPipe_translated_rData_specialNaN;
  assign _zz_when_Bf16Arithmetic_l96 = (_zz__zz_when_Bf16Arithmetic_l96 + _zz__zz_when_Bf16Arithmetic_l96_2);
  assign _zz_when_Bf16Arithmetic_l96_1 = _zz_when_Bf16Arithmetic_l96[8];
  assign _zz_when_Bf16Arithmetic_l96_2 = ($signed(io_input_translated_m2sPipe_translated_m2sPipe_payload_adjustedExp) + $signed(_zz__zz_when_Bf16Arithmetic_l96_2_1));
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
    if(io_input_translated_m2sPipe_translated_m2sPipe_payload_specialZero) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = {io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign,15'h0};
    end
    if(io_input_translated_m2sPipe_translated_m2sPipe_payload_specialInf) begin
      _zz_io_input_translated_m2sPipe_translated_m2sPipe_translated_payload = {io_input_translated_m2sPipe_translated_m2sPipe_payload_resultSign,15'h7f80};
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
      io_input_translated_rData_resultSign <= io_input_translated_payload_resultSign;
      io_input_translated_rData_sigA <= io_input_translated_payload_sigA;
      io_input_translated_rData_sigB <= io_input_translated_payload_sigB;
      io_input_translated_rData_biasedExpBase <= io_input_translated_payload_biasedExpBase;
      io_input_translated_rData_specialZero <= io_input_translated_payload_specialZero;
      io_input_translated_rData_specialInf <= io_input_translated_payload_specialInf;
      io_input_translated_rData_specialNaN <= io_input_translated_payload_specialNaN;
    end
    if(io_input_translated_m2sPipe_translated_ready) begin
      io_input_translated_m2sPipe_translated_rData_resultSign <= io_input_translated_m2sPipe_translated_payload_resultSign;
      io_input_translated_m2sPipe_translated_rData_adjustedSig <= io_input_translated_m2sPipe_translated_payload_adjustedSig;
      io_input_translated_m2sPipe_translated_rData_adjustedExp <= io_input_translated_m2sPipe_translated_payload_adjustedExp;
      io_input_translated_m2sPipe_translated_rData_specialZero <= io_input_translated_m2sPipe_translated_payload_specialZero;
      io_input_translated_m2sPipe_translated_rData_specialInf <= io_input_translated_m2sPipe_translated_payload_specialInf;
      io_input_translated_m2sPipe_translated_rData_specialNaN <= io_input_translated_m2sPipe_translated_payload_specialNaN;
    end
    if(io_input_translated_m2sPipe_translated_m2sPipe_translated_ready) begin
      io_input_translated_m2sPipe_translated_m2sPipe_translated_rData <= io_input_translated_m2sPipe_translated_m2sPipe_translated_payload;
    end
  end


endmodule
