// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : Bf16Mul

`timescale 1ns/1ps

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
