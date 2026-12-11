// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : ComparatorTree

`timescale 1ns/1ps

module ComparatorTree (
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
  input  wire [31:0]   io_input_payload_items_4_row,
  input  wire [31:0]   io_input_payload_items_4_col,
  input  wire [15:0]   io_input_payload_items_4_value,
  input  wire [15:0]   io_input_payload_items_4_task,
  input  wire          io_input_payload_items_4_last,
  input  wire [31:0]   io_input_payload_items_5_row,
  input  wire [31:0]   io_input_payload_items_5_col,
  input  wire [15:0]   io_input_payload_items_5_value,
  input  wire [15:0]   io_input_payload_items_5_task,
  input  wire          io_input_payload_items_5_last,
  input  wire [31:0]   io_input_payload_items_6_row,
  input  wire [31:0]   io_input_payload_items_6_col,
  input  wire [15:0]   io_input_payload_items_6_value,
  input  wire [15:0]   io_input_payload_items_6_task,
  input  wire          io_input_payload_items_6_last,
  input  wire [31:0]   io_input_payload_items_7_row,
  input  wire [31:0]   io_input_payload_items_7_col,
  input  wire [15:0]   io_input_payload_items_7_value,
  input  wire [15:0]   io_input_payload_items_7_task,
  input  wire          io_input_payload_items_7_last,
  input  wire [7:0]    io_input_payload_mask,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [31:0]   io_output_payload_element_row,
  output wire [31:0]   io_output_payload_element_col,
  output wire [15:0]   io_output_payload_element_value,
  output wire [15:0]   io_output_payload_element_task,
  output wire          io_output_payload_element_last,
  output wire [2:0]    io_output_payload_winnerIndex,
  input  wire          clk,
  input  wire          reset
);

  wire                _zz__zz_winnerCell_element_value_4;
  wire                _zz__zz_winnerCell_element_value_9;
  wire                _zz__zz_winnerCell_element_value_14;
  wire                _zz__zz_winnerCell_element_value_19;
  wire                _zz__zz_winnerCell_element_value_22;
  wire                _zz__zz_winnerCell_element_value_25;
  wire                _zz__zz_winnerCell_valid_8;
  wire                currentLevel_0_valid;
  wire       [31:0]   currentLevel_0_element_row;
  wire       [31:0]   currentLevel_0_element_col;
  wire       [15:0]   currentLevel_0_element_value;
  wire       [15:0]   currentLevel_0_element_task;
  wire                currentLevel_0_element_last;
  wire       [2:0]    currentLevel_0_index;
  wire                currentLevel_1_valid;
  wire       [31:0]   currentLevel_1_element_row;
  wire       [31:0]   currentLevel_1_element_col;
  wire       [15:0]   currentLevel_1_element_value;
  wire       [15:0]   currentLevel_1_element_task;
  wire                currentLevel_1_element_last;
  wire       [2:0]    currentLevel_1_index;
  wire                currentLevel_2_valid;
  wire       [31:0]   currentLevel_2_element_row;
  wire       [31:0]   currentLevel_2_element_col;
  wire       [15:0]   currentLevel_2_element_value;
  wire       [15:0]   currentLevel_2_element_task;
  wire                currentLevel_2_element_last;
  wire       [2:0]    currentLevel_2_index;
  wire                currentLevel_3_valid;
  wire       [31:0]   currentLevel_3_element_row;
  wire       [31:0]   currentLevel_3_element_col;
  wire       [15:0]   currentLevel_3_element_value;
  wire       [15:0]   currentLevel_3_element_task;
  wire                currentLevel_3_element_last;
  wire       [2:0]    currentLevel_3_index;
  wire                currentLevel_4_valid;
  wire       [31:0]   currentLevel_4_element_row;
  wire       [31:0]   currentLevel_4_element_col;
  wire       [15:0]   currentLevel_4_element_value;
  wire       [15:0]   currentLevel_4_element_task;
  wire                currentLevel_4_element_last;
  wire       [2:0]    currentLevel_4_index;
  wire                currentLevel_5_valid;
  wire       [31:0]   currentLevel_5_element_row;
  wire       [31:0]   currentLevel_5_element_col;
  wire       [15:0]   currentLevel_5_element_value;
  wire       [15:0]   currentLevel_5_element_task;
  wire                currentLevel_5_element_last;
  wire       [2:0]    currentLevel_5_index;
  wire                currentLevel_6_valid;
  wire       [31:0]   currentLevel_6_element_row;
  wire       [31:0]   currentLevel_6_element_col;
  wire       [15:0]   currentLevel_6_element_value;
  wire       [15:0]   currentLevel_6_element_task;
  wire                currentLevel_6_element_last;
  wire       [2:0]    currentLevel_6_index;
  wire                currentLevel_7_valid;
  wire       [31:0]   currentLevel_7_element_row;
  wire       [31:0]   currentLevel_7_element_col;
  wire       [15:0]   currentLevel_7_element_value;
  wire       [15:0]   currentLevel_7_element_task;
  wire                currentLevel_7_element_last;
  wire       [2:0]    currentLevel_7_index;
  wire                _zz_winnerCell_valid;
  wire       [31:0]   _zz_winnerCell_element_row;
  wire       [31:0]   _zz_winnerCell_element_col;
  wire       [15:0]   _zz_winnerCell_element_value;
  wire       [2:0]    _zz_winnerCell_element_value_1;
  wire                _zz_winnerCell_element_value_2;
  wire                _zz_winnerCell_element_value_3;
  wire                _zz_winnerCell_element_value_4;
  wire                _zz_winnerCell_valid_1;
  wire       [31:0]   _zz_winnerCell_element_row_1;
  wire       [31:0]   _zz_winnerCell_element_col_1;
  wire       [15:0]   _zz_winnerCell_element_value_5;
  wire       [2:0]    _zz_winnerCell_element_value_6;
  wire                _zz_winnerCell_element_value_7;
  wire                _zz_winnerCell_element_value_8;
  wire                _zz_winnerCell_element_value_9;
  wire                _zz_winnerCell_valid_2;
  wire       [31:0]   _zz_winnerCell_element_row_2;
  wire       [31:0]   _zz_winnerCell_element_col_2;
  wire       [15:0]   _zz_winnerCell_element_value_10;
  wire       [2:0]    _zz_winnerCell_element_value_11;
  wire                _zz_winnerCell_element_value_12;
  wire                _zz_winnerCell_element_value_13;
  wire                _zz_winnerCell_element_value_14;
  wire                _zz_winnerCell_valid_3;
  wire       [31:0]   _zz_winnerCell_element_row_3;
  wire       [31:0]   _zz_winnerCell_element_col_3;
  wire       [15:0]   _zz_winnerCell_element_value_15;
  wire       [2:0]    _zz_winnerCell_element_value_16;
  wire                _zz_winnerCell_element_value_17;
  wire                _zz_winnerCell_element_value_18;
  wire                _zz_winnerCell_element_value_19;
  wire                _zz_winnerCell_valid_4;
  wire       [31:0]   _zz_winnerCell_element_row_4;
  wire       [31:0]   _zz_winnerCell_element_col_4;
  wire       [15:0]   _zz_winnerCell_element_task;
  wire       [2:0]    _zz_winnerCell_index;
  wire                _zz_winnerCell_element_value_20;
  wire                _zz_winnerCell_element_value_21;
  wire                _zz_winnerCell_element_value_22;
  wire                _zz_winnerCell_valid_5;
  wire       [31:0]   _zz_winnerCell_element_row_5;
  wire       [31:0]   _zz_winnerCell_element_col_5;
  wire       [15:0]   _zz_winnerCell_element_task_1;
  wire       [2:0]    _zz_winnerCell_index_1;
  wire                _zz_winnerCell_element_value_23;
  wire                _zz_winnerCell_element_value_24;
  wire                _zz_winnerCell_element_value_25;
  wire                winnerCell_valid;
  wire       [31:0]   winnerCell_element_row;
  wire       [31:0]   winnerCell_element_col;
  wire       [15:0]   winnerCell_element_value;
  wire       [15:0]   winnerCell_element_task;
  wire                winnerCell_element_last;
  wire       [2:0]    winnerCell_index;
  wire                _zz_winnerCell_valid_6;
  wire                _zz_winnerCell_valid_7;
  wire                _zz_winnerCell_valid_8;
  wire                selectedStream_valid;
  reg                 selectedStream_ready;
  wire       [31:0]   selectedStream_payload_element_row;
  wire       [31:0]   selectedStream_payload_element_col;
  wire       [15:0]   selectedStream_payload_element_value;
  wire       [15:0]   selectedStream_payload_element_task;
  wire                selectedStream_payload_element_last;
  wire       [2:0]    selectedStream_payload_winnerIndex;
  wire                selectedStream_m2sPipe_valid;
  wire                selectedStream_m2sPipe_ready;
  wire       [31:0]   selectedStream_m2sPipe_payload_element_row;
  wire       [31:0]   selectedStream_m2sPipe_payload_element_col;
  wire       [15:0]   selectedStream_m2sPipe_payload_element_value;
  wire       [15:0]   selectedStream_m2sPipe_payload_element_task;
  wire                selectedStream_m2sPipe_payload_element_last;
  wire       [2:0]    selectedStream_m2sPipe_payload_winnerIndex;
  reg                 selectedStream_rValid;
  reg        [31:0]   selectedStream_rData_element_row;
  reg        [31:0]   selectedStream_rData_element_col;
  reg        [15:0]   selectedStream_rData_element_value;
  reg        [15:0]   selectedStream_rData_element_task;
  reg                 selectedStream_rData_element_last;
  reg        [2:0]    selectedStream_rData_winnerIndex;
  wire                when_Stream_l477;

  assign _zz__zz_winnerCell_element_value_4 = (currentLevel_1_element_row < currentLevel_0_element_row);
  assign _zz__zz_winnerCell_element_value_9 = (currentLevel_3_element_row < currentLevel_2_element_row);
  assign _zz__zz_winnerCell_element_value_14 = (currentLevel_5_element_row < currentLevel_4_element_row);
  assign _zz__zz_winnerCell_element_value_19 = (currentLevel_7_element_row < currentLevel_6_element_row);
  assign _zz__zz_winnerCell_element_value_22 = (_zz_winnerCell_element_row_1 < _zz_winnerCell_element_row);
  assign _zz__zz_winnerCell_element_value_25 = (_zz_winnerCell_element_row_3 < _zz_winnerCell_element_row_2);
  assign _zz__zz_winnerCell_valid_8 = (_zz_winnerCell_element_row_5 < _zz_winnerCell_element_row_4);
  assign currentLevel_0_valid = io_input_payload_mask[0];
  assign currentLevel_0_element_row = io_input_payload_items_0_row;
  assign currentLevel_0_element_col = io_input_payload_items_0_col;
  assign currentLevel_0_element_value = io_input_payload_items_0_value;
  assign currentLevel_0_element_task = io_input_payload_items_0_task;
  assign currentLevel_0_element_last = io_input_payload_items_0_last;
  assign currentLevel_0_index = 3'b000;
  assign currentLevel_1_valid = io_input_payload_mask[1];
  assign currentLevel_1_element_row = io_input_payload_items_1_row;
  assign currentLevel_1_element_col = io_input_payload_items_1_col;
  assign currentLevel_1_element_value = io_input_payload_items_1_value;
  assign currentLevel_1_element_task = io_input_payload_items_1_task;
  assign currentLevel_1_element_last = io_input_payload_items_1_last;
  assign currentLevel_1_index = 3'b001;
  assign currentLevel_2_valid = io_input_payload_mask[2];
  assign currentLevel_2_element_row = io_input_payload_items_2_row;
  assign currentLevel_2_element_col = io_input_payload_items_2_col;
  assign currentLevel_2_element_value = io_input_payload_items_2_value;
  assign currentLevel_2_element_task = io_input_payload_items_2_task;
  assign currentLevel_2_element_last = io_input_payload_items_2_last;
  assign currentLevel_2_index = 3'b010;
  assign currentLevel_3_valid = io_input_payload_mask[3];
  assign currentLevel_3_element_row = io_input_payload_items_3_row;
  assign currentLevel_3_element_col = io_input_payload_items_3_col;
  assign currentLevel_3_element_value = io_input_payload_items_3_value;
  assign currentLevel_3_element_task = io_input_payload_items_3_task;
  assign currentLevel_3_element_last = io_input_payload_items_3_last;
  assign currentLevel_3_index = 3'b011;
  assign currentLevel_4_valid = io_input_payload_mask[4];
  assign currentLevel_4_element_row = io_input_payload_items_4_row;
  assign currentLevel_4_element_col = io_input_payload_items_4_col;
  assign currentLevel_4_element_value = io_input_payload_items_4_value;
  assign currentLevel_4_element_task = io_input_payload_items_4_task;
  assign currentLevel_4_element_last = io_input_payload_items_4_last;
  assign currentLevel_4_index = 3'b100;
  assign currentLevel_5_valid = io_input_payload_mask[5];
  assign currentLevel_5_element_row = io_input_payload_items_5_row;
  assign currentLevel_5_element_col = io_input_payload_items_5_col;
  assign currentLevel_5_element_value = io_input_payload_items_5_value;
  assign currentLevel_5_element_task = io_input_payload_items_5_task;
  assign currentLevel_5_element_last = io_input_payload_items_5_last;
  assign currentLevel_5_index = 3'b101;
  assign currentLevel_6_valid = io_input_payload_mask[6];
  assign currentLevel_6_element_row = io_input_payload_items_6_row;
  assign currentLevel_6_element_col = io_input_payload_items_6_col;
  assign currentLevel_6_element_value = io_input_payload_items_6_value;
  assign currentLevel_6_element_task = io_input_payload_items_6_task;
  assign currentLevel_6_element_last = io_input_payload_items_6_last;
  assign currentLevel_6_index = 3'b110;
  assign currentLevel_7_valid = io_input_payload_mask[7];
  assign currentLevel_7_element_row = io_input_payload_items_7_row;
  assign currentLevel_7_element_col = io_input_payload_items_7_col;
  assign currentLevel_7_element_value = io_input_payload_items_7_value;
  assign currentLevel_7_element_task = io_input_payload_items_7_task;
  assign currentLevel_7_element_last = io_input_payload_items_7_last;
  assign currentLevel_7_index = 3'b111;
  assign _zz_winnerCell_element_value_2 = (currentLevel_1_element_task == currentLevel_0_element_task);
  assign _zz_winnerCell_element_value_3 = (currentLevel_1_element_row == currentLevel_0_element_row);
  assign _zz_winnerCell_element_value_4 = ((currentLevel_1_valid && (! currentLevel_0_valid)) || ((currentLevel_1_valid == currentLevel_0_valid) && ((((currentLevel_1_element_task < currentLevel_0_element_task) || (_zz_winnerCell_element_value_2 && _zz__zz_winnerCell_element_value_4)) || ((_zz_winnerCell_element_value_2 && _zz_winnerCell_element_value_3) && (currentLevel_1_element_col < currentLevel_0_element_col))) || (((_zz_winnerCell_element_value_2 && _zz_winnerCell_element_value_3) && (currentLevel_1_element_col == currentLevel_0_element_col)) && (currentLevel_1_index < currentLevel_0_index)))));
  assign _zz_winnerCell_valid = (_zz_winnerCell_element_value_4 ? currentLevel_1_valid : currentLevel_0_valid);
  assign _zz_winnerCell_element_row = (_zz_winnerCell_element_value_4 ? currentLevel_1_element_row : currentLevel_0_element_row);
  assign _zz_winnerCell_element_col = (_zz_winnerCell_element_value_4 ? currentLevel_1_element_col : currentLevel_0_element_col);
  assign _zz_winnerCell_element_value = (_zz_winnerCell_element_value_4 ? currentLevel_1_element_task : currentLevel_0_element_task);
  assign _zz_winnerCell_element_value_1 = (_zz_winnerCell_element_value_4 ? currentLevel_1_index : currentLevel_0_index);
  assign _zz_winnerCell_element_value_7 = (currentLevel_3_element_task == currentLevel_2_element_task);
  assign _zz_winnerCell_element_value_8 = (currentLevel_3_element_row == currentLevel_2_element_row);
  assign _zz_winnerCell_element_value_9 = ((currentLevel_3_valid && (! currentLevel_2_valid)) || ((currentLevel_3_valid == currentLevel_2_valid) && ((((currentLevel_3_element_task < currentLevel_2_element_task) || (_zz_winnerCell_element_value_7 && _zz__zz_winnerCell_element_value_9)) || ((_zz_winnerCell_element_value_7 && _zz_winnerCell_element_value_8) && (currentLevel_3_element_col < currentLevel_2_element_col))) || (((_zz_winnerCell_element_value_7 && _zz_winnerCell_element_value_8) && (currentLevel_3_element_col == currentLevel_2_element_col)) && (currentLevel_3_index < currentLevel_2_index)))));
  assign _zz_winnerCell_valid_1 = (_zz_winnerCell_element_value_9 ? currentLevel_3_valid : currentLevel_2_valid);
  assign _zz_winnerCell_element_row_1 = (_zz_winnerCell_element_value_9 ? currentLevel_3_element_row : currentLevel_2_element_row);
  assign _zz_winnerCell_element_col_1 = (_zz_winnerCell_element_value_9 ? currentLevel_3_element_col : currentLevel_2_element_col);
  assign _zz_winnerCell_element_value_5 = (_zz_winnerCell_element_value_9 ? currentLevel_3_element_task : currentLevel_2_element_task);
  assign _zz_winnerCell_element_value_6 = (_zz_winnerCell_element_value_9 ? currentLevel_3_index : currentLevel_2_index);
  assign _zz_winnerCell_element_value_12 = (currentLevel_5_element_task == currentLevel_4_element_task);
  assign _zz_winnerCell_element_value_13 = (currentLevel_5_element_row == currentLevel_4_element_row);
  assign _zz_winnerCell_element_value_14 = ((currentLevel_5_valid && (! currentLevel_4_valid)) || ((currentLevel_5_valid == currentLevel_4_valid) && ((((currentLevel_5_element_task < currentLevel_4_element_task) || (_zz_winnerCell_element_value_12 && _zz__zz_winnerCell_element_value_14)) || ((_zz_winnerCell_element_value_12 && _zz_winnerCell_element_value_13) && (currentLevel_5_element_col < currentLevel_4_element_col))) || (((_zz_winnerCell_element_value_12 && _zz_winnerCell_element_value_13) && (currentLevel_5_element_col == currentLevel_4_element_col)) && (currentLevel_5_index < currentLevel_4_index)))));
  assign _zz_winnerCell_valid_2 = (_zz_winnerCell_element_value_14 ? currentLevel_5_valid : currentLevel_4_valid);
  assign _zz_winnerCell_element_row_2 = (_zz_winnerCell_element_value_14 ? currentLevel_5_element_row : currentLevel_4_element_row);
  assign _zz_winnerCell_element_col_2 = (_zz_winnerCell_element_value_14 ? currentLevel_5_element_col : currentLevel_4_element_col);
  assign _zz_winnerCell_element_value_10 = (_zz_winnerCell_element_value_14 ? currentLevel_5_element_task : currentLevel_4_element_task);
  assign _zz_winnerCell_element_value_11 = (_zz_winnerCell_element_value_14 ? currentLevel_5_index : currentLevel_4_index);
  assign _zz_winnerCell_element_value_17 = (currentLevel_7_element_task == currentLevel_6_element_task);
  assign _zz_winnerCell_element_value_18 = (currentLevel_7_element_row == currentLevel_6_element_row);
  assign _zz_winnerCell_element_value_19 = ((currentLevel_7_valid && (! currentLevel_6_valid)) || ((currentLevel_7_valid == currentLevel_6_valid) && ((((currentLevel_7_element_task < currentLevel_6_element_task) || (_zz_winnerCell_element_value_17 && _zz__zz_winnerCell_element_value_19)) || ((_zz_winnerCell_element_value_17 && _zz_winnerCell_element_value_18) && (currentLevel_7_element_col < currentLevel_6_element_col))) || (((_zz_winnerCell_element_value_17 && _zz_winnerCell_element_value_18) && (currentLevel_7_element_col == currentLevel_6_element_col)) && (currentLevel_7_index < currentLevel_6_index)))));
  assign _zz_winnerCell_valid_3 = (_zz_winnerCell_element_value_19 ? currentLevel_7_valid : currentLevel_6_valid);
  assign _zz_winnerCell_element_row_3 = (_zz_winnerCell_element_value_19 ? currentLevel_7_element_row : currentLevel_6_element_row);
  assign _zz_winnerCell_element_col_3 = (_zz_winnerCell_element_value_19 ? currentLevel_7_element_col : currentLevel_6_element_col);
  assign _zz_winnerCell_element_value_15 = (_zz_winnerCell_element_value_19 ? currentLevel_7_element_task : currentLevel_6_element_task);
  assign _zz_winnerCell_element_value_16 = (_zz_winnerCell_element_value_19 ? currentLevel_7_index : currentLevel_6_index);
  assign _zz_winnerCell_element_value_20 = (_zz_winnerCell_element_value_5 == _zz_winnerCell_element_value);
  assign _zz_winnerCell_element_value_21 = (_zz_winnerCell_element_row_1 == _zz_winnerCell_element_row);
  assign _zz_winnerCell_element_value_22 = ((_zz_winnerCell_valid_1 && (! _zz_winnerCell_valid)) || ((_zz_winnerCell_valid_1 == _zz_winnerCell_valid) && ((((_zz_winnerCell_element_value_5 < _zz_winnerCell_element_value) || (_zz_winnerCell_element_value_20 && _zz__zz_winnerCell_element_value_22)) || ((_zz_winnerCell_element_value_20 && _zz_winnerCell_element_value_21) && (_zz_winnerCell_element_col_1 < _zz_winnerCell_element_col))) || (((_zz_winnerCell_element_value_20 && _zz_winnerCell_element_value_21) && (_zz_winnerCell_element_col_1 == _zz_winnerCell_element_col)) && (_zz_winnerCell_element_value_6 < _zz_winnerCell_element_value_1)))));
  assign _zz_winnerCell_valid_4 = (_zz_winnerCell_element_value_22 ? _zz_winnerCell_valid_1 : _zz_winnerCell_valid);
  assign _zz_winnerCell_element_row_4 = (_zz_winnerCell_element_value_22 ? _zz_winnerCell_element_row_1 : _zz_winnerCell_element_row);
  assign _zz_winnerCell_element_col_4 = (_zz_winnerCell_element_value_22 ? _zz_winnerCell_element_col_1 : _zz_winnerCell_element_col);
  assign _zz_winnerCell_element_task = (_zz_winnerCell_element_value_22 ? _zz_winnerCell_element_value_5 : _zz_winnerCell_element_value);
  assign _zz_winnerCell_index = (_zz_winnerCell_element_value_22 ? _zz_winnerCell_element_value_6 : _zz_winnerCell_element_value_1);
  assign _zz_winnerCell_element_value_23 = (_zz_winnerCell_element_value_15 == _zz_winnerCell_element_value_10);
  assign _zz_winnerCell_element_value_24 = (_zz_winnerCell_element_row_3 == _zz_winnerCell_element_row_2);
  assign _zz_winnerCell_element_value_25 = ((_zz_winnerCell_valid_3 && (! _zz_winnerCell_valid_2)) || ((_zz_winnerCell_valid_3 == _zz_winnerCell_valid_2) && ((((_zz_winnerCell_element_value_15 < _zz_winnerCell_element_value_10) || (_zz_winnerCell_element_value_23 && _zz__zz_winnerCell_element_value_25)) || ((_zz_winnerCell_element_value_23 && _zz_winnerCell_element_value_24) && (_zz_winnerCell_element_col_3 < _zz_winnerCell_element_col_2))) || (((_zz_winnerCell_element_value_23 && _zz_winnerCell_element_value_24) && (_zz_winnerCell_element_col_3 == _zz_winnerCell_element_col_2)) && (_zz_winnerCell_element_value_16 < _zz_winnerCell_element_value_11)))));
  assign _zz_winnerCell_valid_5 = (_zz_winnerCell_element_value_25 ? _zz_winnerCell_valid_3 : _zz_winnerCell_valid_2);
  assign _zz_winnerCell_element_row_5 = (_zz_winnerCell_element_value_25 ? _zz_winnerCell_element_row_3 : _zz_winnerCell_element_row_2);
  assign _zz_winnerCell_element_col_5 = (_zz_winnerCell_element_value_25 ? _zz_winnerCell_element_col_3 : _zz_winnerCell_element_col_2);
  assign _zz_winnerCell_element_task_1 = (_zz_winnerCell_element_value_25 ? _zz_winnerCell_element_value_15 : _zz_winnerCell_element_value_10);
  assign _zz_winnerCell_index_1 = (_zz_winnerCell_element_value_25 ? _zz_winnerCell_element_value_16 : _zz_winnerCell_element_value_11);
  assign _zz_winnerCell_valid_6 = (_zz_winnerCell_element_task_1 == _zz_winnerCell_element_task);
  assign _zz_winnerCell_valid_7 = (_zz_winnerCell_element_row_5 == _zz_winnerCell_element_row_4);
  assign _zz_winnerCell_valid_8 = ((_zz_winnerCell_valid_5 && (! _zz_winnerCell_valid_4)) || ((_zz_winnerCell_valid_5 == _zz_winnerCell_valid_4) && ((((_zz_winnerCell_element_task_1 < _zz_winnerCell_element_task) || (_zz_winnerCell_valid_6 && _zz__zz_winnerCell_valid_8)) || ((_zz_winnerCell_valid_6 && _zz_winnerCell_valid_7) && (_zz_winnerCell_element_col_5 < _zz_winnerCell_element_col_4))) || (((_zz_winnerCell_valid_6 && _zz_winnerCell_valid_7) && (_zz_winnerCell_element_col_5 == _zz_winnerCell_element_col_4)) && (_zz_winnerCell_index_1 < _zz_winnerCell_index)))));
  assign winnerCell_valid = (_zz_winnerCell_valid_8 ? _zz_winnerCell_valid_5 : _zz_winnerCell_valid_4);
  assign winnerCell_element_row = (_zz_winnerCell_valid_8 ? _zz_winnerCell_element_row_5 : _zz_winnerCell_element_row_4);
  assign winnerCell_element_col = (_zz_winnerCell_valid_8 ? _zz_winnerCell_element_col_5 : _zz_winnerCell_element_col_4);
  assign winnerCell_element_value = (_zz_winnerCell_valid_8 ? (_zz_winnerCell_element_value_25 ? (_zz_winnerCell_element_value_19 ? currentLevel_7_element_value : currentLevel_6_element_value) : (_zz_winnerCell_element_value_14 ? currentLevel_5_element_value : currentLevel_4_element_value)) : (_zz_winnerCell_element_value_22 ? (_zz_winnerCell_element_value_9 ? currentLevel_3_element_value : currentLevel_2_element_value) : (_zz_winnerCell_element_value_4 ? currentLevel_1_element_value : currentLevel_0_element_value)));
  assign winnerCell_element_task = (_zz_winnerCell_valid_8 ? _zz_winnerCell_element_task_1 : _zz_winnerCell_element_task);
  assign winnerCell_element_last = (_zz_winnerCell_valid_8 ? (_zz_winnerCell_element_value_25 ? (_zz_winnerCell_element_value_19 ? currentLevel_7_element_last : currentLevel_6_element_last) : (_zz_winnerCell_element_value_14 ? currentLevel_5_element_last : currentLevel_4_element_last)) : (_zz_winnerCell_element_value_22 ? (_zz_winnerCell_element_value_9 ? currentLevel_3_element_last : currentLevel_2_element_last) : (_zz_winnerCell_element_value_4 ? currentLevel_1_element_last : currentLevel_0_element_last)));
  assign winnerCell_index = (_zz_winnerCell_valid_8 ? _zz_winnerCell_index_1 : _zz_winnerCell_index);
  assign selectedStream_valid = (io_input_valid && winnerCell_valid);
  assign io_input_ready = (selectedStream_ready || (! winnerCell_valid));
  assign selectedStream_payload_element_row = winnerCell_element_row;
  assign selectedStream_payload_element_col = winnerCell_element_col;
  assign selectedStream_payload_element_value = winnerCell_element_value;
  assign selectedStream_payload_element_task = winnerCell_element_task;
  assign selectedStream_payload_element_last = winnerCell_element_last;
  assign selectedStream_payload_winnerIndex = winnerCell_index;
  always @(*) begin
    selectedStream_ready = selectedStream_m2sPipe_ready;
    if(when_Stream_l477) begin
      selectedStream_ready = 1'b1;
    end
  end

  assign when_Stream_l477 = (! selectedStream_m2sPipe_valid);
  assign selectedStream_m2sPipe_valid = selectedStream_rValid;
  assign selectedStream_m2sPipe_payload_element_row = selectedStream_rData_element_row;
  assign selectedStream_m2sPipe_payload_element_col = selectedStream_rData_element_col;
  assign selectedStream_m2sPipe_payload_element_value = selectedStream_rData_element_value;
  assign selectedStream_m2sPipe_payload_element_task = selectedStream_rData_element_task;
  assign selectedStream_m2sPipe_payload_element_last = selectedStream_rData_element_last;
  assign selectedStream_m2sPipe_payload_winnerIndex = selectedStream_rData_winnerIndex;
  assign io_output_valid = selectedStream_m2sPipe_valid;
  assign selectedStream_m2sPipe_ready = io_output_ready;
  assign io_output_payload_element_row = selectedStream_m2sPipe_payload_element_row;
  assign io_output_payload_element_col = selectedStream_m2sPipe_payload_element_col;
  assign io_output_payload_element_value = selectedStream_m2sPipe_payload_element_value;
  assign io_output_payload_element_task = selectedStream_m2sPipe_payload_element_task;
  assign io_output_payload_element_last = selectedStream_m2sPipe_payload_element_last;
  assign io_output_payload_winnerIndex = selectedStream_m2sPipe_payload_winnerIndex;
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      selectedStream_rValid <= 1'b0;
    end else begin
      if(selectedStream_ready) begin
        selectedStream_rValid <= selectedStream_valid;
      end
    end
  end

  always @(posedge clk) begin
    if(selectedStream_ready) begin
      selectedStream_rData_element_row <= selectedStream_payload_element_row;
      selectedStream_rData_element_col <= selectedStream_payload_element_col;
      selectedStream_rData_element_value <= selectedStream_payload_element_value;
      selectedStream_rData_element_task <= selectedStream_payload_element_task;
      selectedStream_rData_element_last <= selectedStream_payload_element_last;
      selectedStream_rData_winnerIndex <= selectedStream_payload_winnerIndex;
    end
  end


endmodule
