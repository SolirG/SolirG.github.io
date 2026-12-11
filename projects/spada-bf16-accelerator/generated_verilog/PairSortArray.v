// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : PairSortArray

`timescale 1ns/1ps

module PairSortArray (
  input  wire          io_input_valid,
  output wire          io_input_ready,
  input  wire [31:0]   io_input_payload_items_0_row,
  input  wire [31:0]   io_input_payload_items_0_col,
  input  wire [15:0]   io_input_payload_items_0_value,
  input  wire [15:0]   io_input_payload_items_0_task,
  input  wire          io_input_payload_items_0_last,
  input  wire [31:0]   io_input_payload_items_1_row,
  input  wire [31:0]   io_input_payload_items_1_col,
  input  wire [15:0]   io_input_payload_items_1_value,
  input  wire [15:0]   io_input_payload_items_1_task,
  input  wire          io_input_payload_items_1_last,
  input  wire [31:0]   io_input_payload_items_2_row,
  input  wire [31:0]   io_input_payload_items_2_col,
  input  wire [15:0]   io_input_payload_items_2_value,
  input  wire [15:0]   io_input_payload_items_2_task,
  input  wire          io_input_payload_items_2_last,
  input  wire [31:0]   io_input_payload_items_3_row,
  input  wire [31:0]   io_input_payload_items_3_col,
  input  wire [15:0]   io_input_payload_items_3_value,
  input  wire [15:0]   io_input_payload_items_3_task,
  input  wire          io_input_payload_items_3_last,
  input  wire [3:0]    io_input_payload_mask,
  input  wire          io_input_payload_allowSharing,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [31:0]   io_output_payload_items_0_row,
  output wire [31:0]   io_output_payload_items_0_col,
  output wire [15:0]   io_output_payload_items_0_value,
  output wire [15:0]   io_output_payload_items_0_task,
  output wire          io_output_payload_items_0_last,
  output wire [31:0]   io_output_payload_items_1_row,
  output wire [31:0]   io_output_payload_items_1_col,
  output wire [15:0]   io_output_payload_items_1_value,
  output wire [15:0]   io_output_payload_items_1_task,
  output wire          io_output_payload_items_1_last,
  output wire [1:0]    io_output_payload_mask,
  output wire [1:0]    io_output_payload_source_0,
  output wire [1:0]    io_output_payload_source_1,
  output wire          io_output_payload_shared,
  input  wire          clk,
  input  wire          reset
);

  wire                _zz_allOneGroup;
  wire                _zz_allOneGroup_1;
  wire                _zz_allOneGroup_2;
  wire                _zz_allOneGroup_3;
  wire                _zz_allOneGroup_4;
  wire                _zz_allOneGroup_5;
  wire                _zz_allOneGroup_6;
  wire                _zz_allOneGroup_7;
  wire                _zz_allOneGroup_8;
  wire                _zz_allOneGroup_9;
  wire                _zz_allOneGroup_10;
  wire                _zz_allOneGroup_11;
  wire                _zz_allOneGroup_12;
  wire                _zz_allOneGroup_13;
  reg        [31:0]   _zz__zz_sharedFirstIdx_5;
  reg        [31:0]   _zz__zz_sharedFirstIdx_8;
  reg        [31:0]   _zz_sharedFirstIdx_11;
  reg        [31:0]   _zz__zz_sharedSecondIdx_3;
  reg        [31:0]   _zz__zz_sharedSecondIdx_6;
  reg        [31:0]   _zz_sharedSecondIdx_9;
  reg        [31:0]   _zz_leftOnlyIdx_5;
  reg        [31:0]   _zz_rightOnlyIdx_5;
  reg        [31:0]   _zz_selected_payload_items_0_row;
  reg        [31:0]   _zz_selected_payload_items_0_col;
  reg        [15:0]   _zz_selected_payload_items_0_value;
  reg        [15:0]   _zz_selected_payload_items_0_task;
  reg                 _zz_selected_payload_items_0_last;
  reg        [31:0]   _zz_selected_payload_items_1_row;
  reg        [31:0]   _zz_selected_payload_items_1_col;
  reg        [15:0]   _zz_selected_payload_items_1_value;
  reg        [15:0]   _zz_selected_payload_items_1_task;
  reg                 _zz_selected_payload_items_1_last;
  wire                allOneGroup;
  wire                useShared;
  wire       [1:0]    _zz_sharedFirstIdx;
  wire                _zz_sharedFirstIdx_1;
  wire       [1:0]    _zz_sharedFirstIdx_2;
  wire                _zz_sharedFirstIdx_3;
  wire                _zz_sharedFirstIdx_4;
  wire       [1:0]    _zz_sharedFirstIdx_5;
  wire                _zz_sharedFirstIdx_6;
  wire                _zz_sharedFirstIdx_7;
  wire       [1:0]    _zz_sharedFirstIdx_8;
  wire                _zz_sharedFirstIdx_9;
  wire                _zz_sharedFirstIdx_10;
  wire       [1:0]    sharedFirstIdx;
  wire                sharedFirstValid;
  wire       [1:0]    _zz_sharedSecondIdx;
  wire                _zz_sharedSecondIdx_1;
  wire                _zz_sharedSecondIdx_2;
  wire       [1:0]    _zz_sharedSecondIdx_3;
  wire                _zz_sharedSecondIdx_4;
  wire                _zz_sharedSecondIdx_5;
  wire       [1:0]    _zz_sharedSecondIdx_6;
  wire                _zz_sharedSecondIdx_7;
  wire                _zz_sharedSecondIdx_8;
  wire       [1:0]    sharedSecondIdx;
  wire                sharedSecondValid;
  wire       [1:0]    _zz_leftOnlyIdx;
  wire                _zz_leftOnlyIdx_1;
  wire       [1:0]    _zz_leftOnlyIdx_2;
  wire                _zz_leftOnlyIdx_3;
  wire                _zz_leftOnlyIdx_4;
  wire       [1:0]    leftOnlyIdx;
  wire                leftOnlyValid;
  wire       [1:0]    _zz_rightOnlyIdx;
  wire                _zz_rightOnlyIdx_1;
  wire       [1:0]    _zz_rightOnlyIdx_2;
  wire                _zz_rightOnlyIdx_3;
  wire                _zz_rightOnlyIdx_4;
  wire       [1:0]    rightOnlyIdx;
  wire                rightOnlyValid;
  wire       [1:0]    chosenIdx0;
  wire       [1:0]    chosenIdx1;
  wire                chosenValid0;
  wire                chosenValid1;
  wire                selected_valid;
  reg                 selected_ready;
  wire       [31:0]   selected_payload_items_0_row;
  wire       [31:0]   selected_payload_items_0_col;
  wire       [15:0]   selected_payload_items_0_value;
  wire       [15:0]   selected_payload_items_0_task;
  wire                selected_payload_items_0_last;
  wire       [31:0]   selected_payload_items_1_row;
  wire       [31:0]   selected_payload_items_1_col;
  wire       [15:0]   selected_payload_items_1_value;
  wire       [15:0]   selected_payload_items_1_task;
  wire                selected_payload_items_1_last;
  reg        [1:0]    selected_payload_mask;
  wire       [1:0]    selected_payload_source_0;
  wire       [1:0]    selected_payload_source_1;
  wire                selected_payload_shared;
  wire                selected_m2sPipe_valid;
  wire                selected_m2sPipe_ready;
  wire       [31:0]   selected_m2sPipe_payload_items_0_row;
  wire       [31:0]   selected_m2sPipe_payload_items_0_col;
  wire       [15:0]   selected_m2sPipe_payload_items_0_value;
  wire       [15:0]   selected_m2sPipe_payload_items_0_task;
  wire                selected_m2sPipe_payload_items_0_last;
  wire       [31:0]   selected_m2sPipe_payload_items_1_row;
  wire       [31:0]   selected_m2sPipe_payload_items_1_col;
  wire       [15:0]   selected_m2sPipe_payload_items_1_value;
  wire       [15:0]   selected_m2sPipe_payload_items_1_task;
  wire                selected_m2sPipe_payload_items_1_last;
  wire       [1:0]    selected_m2sPipe_payload_mask;
  wire       [1:0]    selected_m2sPipe_payload_source_0;
  wire       [1:0]    selected_m2sPipe_payload_source_1;
  wire                selected_m2sPipe_payload_shared;
  reg                 selected_rValid;
  reg        [31:0]   selected_rData_items_0_row;
  reg        [31:0]   selected_rData_items_0_col;
  reg        [15:0]   selected_rData_items_0_value;
  reg        [15:0]   selected_rData_items_0_task;
  reg                 selected_rData_items_0_last;
  reg        [31:0]   selected_rData_items_1_row;
  reg        [31:0]   selected_rData_items_1_col;
  reg        [15:0]   selected_rData_items_1_value;
  reg        [15:0]   selected_rData_items_1_task;
  reg                 selected_rData_items_1_last;
  reg        [1:0]    selected_rData_mask;
  reg        [1:0]    selected_rData_source_0;
  reg        [1:0]    selected_rData_source_1;
  reg                 selected_rData_shared;
  wire                when_Stream_l477;

  assign _zz_allOneGroup = (((! _zz_allOneGroup_1) || (! _zz_allOneGroup_2)) || ((io_input_payload_items_0_row == io_input_payload_items_1_row) && (io_input_payload_items_0_task == io_input_payload_items_1_task)));
  assign _zz_allOneGroup_3 = (((! _zz_allOneGroup_4) || (! _zz_allOneGroup_5)) || ((io_input_payload_items_0_row == io_input_payload_items_2_row) && (io_input_payload_items_0_task == io_input_payload_items_2_task)));
  assign _zz_allOneGroup_6 = ((! io_input_payload_mask[0]) || (! io_input_payload_mask[3]));
  assign _zz_allOneGroup_7 = ((io_input_payload_items_0_row == io_input_payload_items_3_row) && (io_input_payload_items_0_task == io_input_payload_items_3_task));
  assign _zz_allOneGroup_8 = (! io_input_payload_mask[1]);
  assign _zz_allOneGroup_9 = (! io_input_payload_mask[2]);
  assign _zz_allOneGroup_10 = (io_input_payload_items_1_row == io_input_payload_items_2_row);
  assign _zz_allOneGroup_11 = (io_input_payload_items_1_task == io_input_payload_items_2_task);
  assign _zz_allOneGroup_12 = io_input_payload_mask[1];
  assign _zz_allOneGroup_13 = io_input_payload_mask[3];
  assign _zz_allOneGroup_1 = io_input_payload_mask[0];
  assign _zz_allOneGroup_2 = io_input_payload_mask[1];
  assign _zz_allOneGroup_4 = io_input_payload_mask[0];
  assign _zz_allOneGroup_5 = io_input_payload_mask[2];
  always @(*) begin
    case(_zz_sharedFirstIdx_2)
      2'b00 : _zz__zz_sharedFirstIdx_5 = io_input_payload_items_0_col;
      2'b01 : _zz__zz_sharedFirstIdx_5 = io_input_payload_items_1_col;
      2'b10 : _zz__zz_sharedFirstIdx_5 = io_input_payload_items_2_col;
      default : _zz__zz_sharedFirstIdx_5 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_sharedFirstIdx_5)
      2'b00 : _zz__zz_sharedFirstIdx_8 = io_input_payload_items_0_col;
      2'b01 : _zz__zz_sharedFirstIdx_8 = io_input_payload_items_1_col;
      2'b10 : _zz__zz_sharedFirstIdx_8 = io_input_payload_items_2_col;
      default : _zz__zz_sharedFirstIdx_8 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_sharedFirstIdx_8)
      2'b00 : _zz_sharedFirstIdx_11 = io_input_payload_items_0_col;
      2'b01 : _zz_sharedFirstIdx_11 = io_input_payload_items_1_col;
      2'b10 : _zz_sharedFirstIdx_11 = io_input_payload_items_2_col;
      default : _zz_sharedFirstIdx_11 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_sharedSecondIdx)
      2'b00 : _zz__zz_sharedSecondIdx_3 = io_input_payload_items_0_col;
      2'b01 : _zz__zz_sharedSecondIdx_3 = io_input_payload_items_1_col;
      2'b10 : _zz__zz_sharedSecondIdx_3 = io_input_payload_items_2_col;
      default : _zz__zz_sharedSecondIdx_3 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_sharedSecondIdx_3)
      2'b00 : _zz__zz_sharedSecondIdx_6 = io_input_payload_items_0_col;
      2'b01 : _zz__zz_sharedSecondIdx_6 = io_input_payload_items_1_col;
      2'b10 : _zz__zz_sharedSecondIdx_6 = io_input_payload_items_2_col;
      default : _zz__zz_sharedSecondIdx_6 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_sharedSecondIdx_6)
      2'b00 : _zz_sharedSecondIdx_9 = io_input_payload_items_0_col;
      2'b01 : _zz_sharedSecondIdx_9 = io_input_payload_items_1_col;
      2'b10 : _zz_sharedSecondIdx_9 = io_input_payload_items_2_col;
      default : _zz_sharedSecondIdx_9 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_leftOnlyIdx_2)
      2'b00 : _zz_leftOnlyIdx_5 = io_input_payload_items_0_col;
      2'b01 : _zz_leftOnlyIdx_5 = io_input_payload_items_1_col;
      2'b10 : _zz_leftOnlyIdx_5 = io_input_payload_items_2_col;
      default : _zz_leftOnlyIdx_5 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(_zz_rightOnlyIdx_2)
      2'b00 : _zz_rightOnlyIdx_5 = io_input_payload_items_0_col;
      2'b01 : _zz_rightOnlyIdx_5 = io_input_payload_items_1_col;
      2'b10 : _zz_rightOnlyIdx_5 = io_input_payload_items_2_col;
      default : _zz_rightOnlyIdx_5 = io_input_payload_items_3_col;
    endcase
  end

  always @(*) begin
    case(chosenIdx0)
      2'b00 : begin
        _zz_selected_payload_items_0_row = io_input_payload_items_0_row;
        _zz_selected_payload_items_0_col = io_input_payload_items_0_col;
        _zz_selected_payload_items_0_value = io_input_payload_items_0_value;
        _zz_selected_payload_items_0_task = io_input_payload_items_0_task;
        _zz_selected_payload_items_0_last = io_input_payload_items_0_last;
      end
      2'b01 : begin
        _zz_selected_payload_items_0_row = io_input_payload_items_1_row;
        _zz_selected_payload_items_0_col = io_input_payload_items_1_col;
        _zz_selected_payload_items_0_value = io_input_payload_items_1_value;
        _zz_selected_payload_items_0_task = io_input_payload_items_1_task;
        _zz_selected_payload_items_0_last = io_input_payload_items_1_last;
      end
      2'b10 : begin
        _zz_selected_payload_items_0_row = io_input_payload_items_2_row;
        _zz_selected_payload_items_0_col = io_input_payload_items_2_col;
        _zz_selected_payload_items_0_value = io_input_payload_items_2_value;
        _zz_selected_payload_items_0_task = io_input_payload_items_2_task;
        _zz_selected_payload_items_0_last = io_input_payload_items_2_last;
      end
      default : begin
        _zz_selected_payload_items_0_row = io_input_payload_items_3_row;
        _zz_selected_payload_items_0_col = io_input_payload_items_3_col;
        _zz_selected_payload_items_0_value = io_input_payload_items_3_value;
        _zz_selected_payload_items_0_task = io_input_payload_items_3_task;
        _zz_selected_payload_items_0_last = io_input_payload_items_3_last;
      end
    endcase
  end

  always @(*) begin
    case(chosenIdx1)
      2'b00 : begin
        _zz_selected_payload_items_1_row = io_input_payload_items_0_row;
        _zz_selected_payload_items_1_col = io_input_payload_items_0_col;
        _zz_selected_payload_items_1_value = io_input_payload_items_0_value;
        _zz_selected_payload_items_1_task = io_input_payload_items_0_task;
        _zz_selected_payload_items_1_last = io_input_payload_items_0_last;
      end
      2'b01 : begin
        _zz_selected_payload_items_1_row = io_input_payload_items_1_row;
        _zz_selected_payload_items_1_col = io_input_payload_items_1_col;
        _zz_selected_payload_items_1_value = io_input_payload_items_1_value;
        _zz_selected_payload_items_1_task = io_input_payload_items_1_task;
        _zz_selected_payload_items_1_last = io_input_payload_items_1_last;
      end
      2'b10 : begin
        _zz_selected_payload_items_1_row = io_input_payload_items_2_row;
        _zz_selected_payload_items_1_col = io_input_payload_items_2_col;
        _zz_selected_payload_items_1_value = io_input_payload_items_2_value;
        _zz_selected_payload_items_1_task = io_input_payload_items_2_task;
        _zz_selected_payload_items_1_last = io_input_payload_items_2_last;
      end
      default : begin
        _zz_selected_payload_items_1_row = io_input_payload_items_3_row;
        _zz_selected_payload_items_1_col = io_input_payload_items_3_col;
        _zz_selected_payload_items_1_value = io_input_payload_items_3_value;
        _zz_selected_payload_items_1_task = io_input_payload_items_3_task;
        _zz_selected_payload_items_1_last = io_input_payload_items_3_last;
      end
    endcase
  end

  assign allOneGroup = (((((_zz_allOneGroup && _zz_allOneGroup_3) && (_zz_allOneGroup_6 || _zz_allOneGroup_7)) && ((_zz_allOneGroup_8 || _zz_allOneGroup_9) || (_zz_allOneGroup_10 && _zz_allOneGroup_11))) && (((! _zz_allOneGroup_12) || (! _zz_allOneGroup_13)) || ((io_input_payload_items_1_row == io_input_payload_items_3_row) && (io_input_payload_items_1_task == io_input_payload_items_3_task)))) && (((! io_input_payload_mask[2]) || (! io_input_payload_mask[3])) || ((io_input_payload_items_2_row == io_input_payload_items_3_row) && (io_input_payload_items_2_task == io_input_payload_items_3_task))));
  assign useShared = (io_input_payload_allowSharing && allOneGroup);
  assign _zz_sharedFirstIdx = 2'b00;
  assign _zz_sharedFirstIdx_1 = 1'b0;
  assign _zz_sharedFirstIdx_2 = 2'b00;
  assign _zz_sharedFirstIdx_3 = (io_input_payload_mask[0] && ((! _zz_sharedFirstIdx_1) || (_zz_sharedFirstIdx != 2'b00)));
  assign _zz_sharedFirstIdx_4 = (io_input_payload_mask[1] && ((! _zz_sharedFirstIdx_1) || (_zz_sharedFirstIdx != 2'b01)));
  assign _zz_sharedFirstIdx_5 = ((_zz_sharedFirstIdx_4 && ((! _zz_sharedFirstIdx_3) || (io_input_payload_items_1_col < _zz__zz_sharedFirstIdx_5))) ? 2'b01 : _zz_sharedFirstIdx_2);
  assign _zz_sharedFirstIdx_6 = (_zz_sharedFirstIdx_3 || _zz_sharedFirstIdx_4);
  assign _zz_sharedFirstIdx_7 = (io_input_payload_mask[2] && ((! _zz_sharedFirstIdx_1) || (_zz_sharedFirstIdx != 2'b10)));
  assign _zz_sharedFirstIdx_8 = ((_zz_sharedFirstIdx_7 && ((! _zz_sharedFirstIdx_6) || (io_input_payload_items_2_col < _zz__zz_sharedFirstIdx_8))) ? 2'b10 : _zz_sharedFirstIdx_5);
  assign _zz_sharedFirstIdx_9 = (_zz_sharedFirstIdx_6 || _zz_sharedFirstIdx_7);
  assign _zz_sharedFirstIdx_10 = (io_input_payload_mask[3] && ((! _zz_sharedFirstIdx_1) || (_zz_sharedFirstIdx != 2'b11)));
  assign sharedFirstIdx = ((_zz_sharedFirstIdx_10 && ((! _zz_sharedFirstIdx_9) || (io_input_payload_items_3_col < _zz_sharedFirstIdx_11))) ? 2'b11 : _zz_sharedFirstIdx_8);
  assign sharedFirstValid = (_zz_sharedFirstIdx_9 || _zz_sharedFirstIdx_10);
  assign _zz_sharedSecondIdx = 2'b00;
  assign _zz_sharedSecondIdx_1 = (io_input_payload_mask[0] && ((! sharedFirstValid) || (sharedFirstIdx != 2'b00)));
  assign _zz_sharedSecondIdx_2 = (io_input_payload_mask[1] && ((! sharedFirstValid) || (sharedFirstIdx != 2'b01)));
  assign _zz_sharedSecondIdx_3 = ((_zz_sharedSecondIdx_2 && ((! _zz_sharedSecondIdx_1) || (io_input_payload_items_1_col < _zz__zz_sharedSecondIdx_3))) ? 2'b01 : _zz_sharedSecondIdx);
  assign _zz_sharedSecondIdx_4 = (_zz_sharedSecondIdx_1 || _zz_sharedSecondIdx_2);
  assign _zz_sharedSecondIdx_5 = (io_input_payload_mask[2] && ((! sharedFirstValid) || (sharedFirstIdx != 2'b10)));
  assign _zz_sharedSecondIdx_6 = ((_zz_sharedSecondIdx_5 && ((! _zz_sharedSecondIdx_4) || (io_input_payload_items_2_col < _zz__zz_sharedSecondIdx_6))) ? 2'b10 : _zz_sharedSecondIdx_3);
  assign _zz_sharedSecondIdx_7 = (_zz_sharedSecondIdx_4 || _zz_sharedSecondIdx_5);
  assign _zz_sharedSecondIdx_8 = (io_input_payload_mask[3] && ((! sharedFirstValid) || (sharedFirstIdx != 2'b11)));
  assign sharedSecondIdx = ((_zz_sharedSecondIdx_8 && ((! _zz_sharedSecondIdx_7) || (io_input_payload_items_3_col < _zz_sharedSecondIdx_9))) ? 2'b11 : _zz_sharedSecondIdx_6);
  assign sharedSecondValid = (_zz_sharedSecondIdx_7 || _zz_sharedSecondIdx_8);
  assign _zz_leftOnlyIdx = 2'b00;
  assign _zz_leftOnlyIdx_1 = 1'b0;
  assign _zz_leftOnlyIdx_2 = 2'b00;
  assign _zz_leftOnlyIdx_3 = (io_input_payload_mask[0] && ((! _zz_leftOnlyIdx_1) || (_zz_leftOnlyIdx != 2'b00)));
  assign _zz_leftOnlyIdx_4 = (io_input_payload_mask[1] && ((! _zz_leftOnlyIdx_1) || (_zz_leftOnlyIdx != 2'b01)));
  assign leftOnlyIdx = ((_zz_leftOnlyIdx_4 && ((! _zz_leftOnlyIdx_3) || (io_input_payload_items_1_col < _zz_leftOnlyIdx_5))) ? 2'b01 : _zz_leftOnlyIdx_2);
  assign leftOnlyValid = (_zz_leftOnlyIdx_3 || _zz_leftOnlyIdx_4);
  assign _zz_rightOnlyIdx = 2'b00;
  assign _zz_rightOnlyIdx_1 = 1'b0;
  assign _zz_rightOnlyIdx_2 = 2'b10;
  assign _zz_rightOnlyIdx_3 = (io_input_payload_mask[2] && ((! _zz_rightOnlyIdx_1) || (_zz_rightOnlyIdx != 2'b10)));
  assign _zz_rightOnlyIdx_4 = (io_input_payload_mask[3] && ((! _zz_rightOnlyIdx_1) || (_zz_rightOnlyIdx != 2'b11)));
  assign rightOnlyIdx = ((_zz_rightOnlyIdx_4 && ((! _zz_rightOnlyIdx_3) || (io_input_payload_items_3_col < _zz_rightOnlyIdx_5))) ? 2'b11 : _zz_rightOnlyIdx_2);
  assign rightOnlyValid = (_zz_rightOnlyIdx_3 || _zz_rightOnlyIdx_4);
  assign chosenIdx0 = (useShared ? sharedFirstIdx : leftOnlyIdx);
  assign chosenIdx1 = (useShared ? sharedSecondIdx : rightOnlyIdx);
  assign chosenValid0 = (useShared ? sharedFirstValid : leftOnlyValid);
  assign chosenValid1 = (useShared ? sharedSecondValid : rightOnlyValid);
  assign selected_valid = io_input_valid;
  assign io_input_ready = selected_ready;
  assign selected_payload_items_0_row = _zz_selected_payload_items_0_row;
  assign selected_payload_items_0_col = _zz_selected_payload_items_0_col;
  assign selected_payload_items_0_value = _zz_selected_payload_items_0_value;
  assign selected_payload_items_0_task = _zz_selected_payload_items_0_task;
  assign selected_payload_items_0_last = _zz_selected_payload_items_0_last;
  assign selected_payload_items_1_row = _zz_selected_payload_items_1_row;
  assign selected_payload_items_1_col = _zz_selected_payload_items_1_col;
  assign selected_payload_items_1_value = _zz_selected_payload_items_1_value;
  assign selected_payload_items_1_task = _zz_selected_payload_items_1_task;
  assign selected_payload_items_1_last = _zz_selected_payload_items_1_last;
  assign selected_payload_source_0 = chosenIdx0;
  assign selected_payload_source_1 = chosenIdx1;
  always @(*) begin
    selected_payload_mask[0] = chosenValid0;
    selected_payload_mask[1] = chosenValid1;
  end

  assign selected_payload_shared = useShared;
  always @(*) begin
    selected_ready = selected_m2sPipe_ready;
    if(when_Stream_l477) begin
      selected_ready = 1'b1;
    end
  end

  assign when_Stream_l477 = (! selected_m2sPipe_valid);
  assign selected_m2sPipe_valid = selected_rValid;
  assign selected_m2sPipe_payload_items_0_row = selected_rData_items_0_row;
  assign selected_m2sPipe_payload_items_0_col = selected_rData_items_0_col;
  assign selected_m2sPipe_payload_items_0_value = selected_rData_items_0_value;
  assign selected_m2sPipe_payload_items_0_task = selected_rData_items_0_task;
  assign selected_m2sPipe_payload_items_0_last = selected_rData_items_0_last;
  assign selected_m2sPipe_payload_items_1_row = selected_rData_items_1_row;
  assign selected_m2sPipe_payload_items_1_col = selected_rData_items_1_col;
  assign selected_m2sPipe_payload_items_1_value = selected_rData_items_1_value;
  assign selected_m2sPipe_payload_items_1_task = selected_rData_items_1_task;
  assign selected_m2sPipe_payload_items_1_last = selected_rData_items_1_last;
  assign selected_m2sPipe_payload_mask = selected_rData_mask;
  assign selected_m2sPipe_payload_source_0 = selected_rData_source_0;
  assign selected_m2sPipe_payload_source_1 = selected_rData_source_1;
  assign selected_m2sPipe_payload_shared = selected_rData_shared;
  assign io_output_valid = selected_m2sPipe_valid;
  assign selected_m2sPipe_ready = io_output_ready;
  assign io_output_payload_items_0_row = selected_m2sPipe_payload_items_0_row;
  assign io_output_payload_items_0_col = selected_m2sPipe_payload_items_0_col;
  assign io_output_payload_items_0_value = selected_m2sPipe_payload_items_0_value;
  assign io_output_payload_items_0_task = selected_m2sPipe_payload_items_0_task;
  assign io_output_payload_items_0_last = selected_m2sPipe_payload_items_0_last;
  assign io_output_payload_items_1_row = selected_m2sPipe_payload_items_1_row;
  assign io_output_payload_items_1_col = selected_m2sPipe_payload_items_1_col;
  assign io_output_payload_items_1_value = selected_m2sPipe_payload_items_1_value;
  assign io_output_payload_items_1_task = selected_m2sPipe_payload_items_1_task;
  assign io_output_payload_items_1_last = selected_m2sPipe_payload_items_1_last;
  assign io_output_payload_mask = selected_m2sPipe_payload_mask;
  assign io_output_payload_source_0 = selected_m2sPipe_payload_source_0;
  assign io_output_payload_source_1 = selected_m2sPipe_payload_source_1;
  assign io_output_payload_shared = selected_m2sPipe_payload_shared;
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      selected_rValid <= 1'b0;
    end else begin
      if(selected_ready) begin
        selected_rValid <= selected_valid;
      end
    end
  end

  always @(posedge clk) begin
    if(selected_ready) begin
      selected_rData_items_0_row <= selected_payload_items_0_row;
      selected_rData_items_0_col <= selected_payload_items_0_col;
      selected_rData_items_0_value <= selected_payload_items_0_value;
      selected_rData_items_0_task <= selected_payload_items_0_task;
      selected_rData_items_0_last <= selected_payload_items_0_last;
      selected_rData_items_1_row <= selected_payload_items_1_row;
      selected_rData_items_1_col <= selected_payload_items_1_col;
      selected_rData_items_1_value <= selected_payload_items_1_value;
      selected_rData_items_1_task <= selected_payload_items_1_task;
      selected_rData_items_1_last <= selected_payload_items_1_last;
      selected_rData_mask <= selected_payload_mask;
      selected_rData_source_0 <= selected_payload_source_0;
      selected_rData_source_1 <= selected_payload_source_1;
      selected_rData_shared <= selected_payload_shared;
    end
  end


endmodule
