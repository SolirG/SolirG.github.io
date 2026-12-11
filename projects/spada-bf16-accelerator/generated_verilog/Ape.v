// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : Ape

`timescale 1ns/1ps

module Ape (
  input  wire          io_inputs_0_valid,
  output wire          io_inputs_0_ready,
  input  wire [31:0]   io_inputs_0_payload_row,
  input  wire [31:0]   io_inputs_0_payload_col,
  input  wire [15:0]   io_inputs_0_payload_value,
  input  wire [15:0]   io_inputs_0_payload_task,
  input  wire          io_inputs_0_payload_last,
  input  wire          io_inputs_1_valid,
  output wire          io_inputs_1_ready,
  input  wire [31:0]   io_inputs_1_payload_row,
  input  wire [31:0]   io_inputs_1_payload_col,
  input  wire [15:0]   io_inputs_1_payload_value,
  input  wire [15:0]   io_inputs_1_payload_task,
  input  wire          io_inputs_1_payload_last,
  input  wire          io_inputs_2_valid,
  output wire          io_inputs_2_ready,
  input  wire [31:0]   io_inputs_2_payload_row,
  input  wire [31:0]   io_inputs_2_payload_col,
  input  wire [15:0]   io_inputs_2_payload_value,
  input  wire [15:0]   io_inputs_2_payload_task,
  input  wire          io_inputs_2_payload_last,
  input  wire          io_inputs_3_valid,
  output wire          io_inputs_3_ready,
  input  wire [31:0]   io_inputs_3_payload_row,
  input  wire [31:0]   io_inputs_3_payload_col,
  input  wire [15:0]   io_inputs_3_payload_value,
  input  wire [15:0]   io_inputs_3_payload_task,
  input  wire          io_inputs_3_payload_last,
  input  wire          io_inputs_4_valid,
  output wire          io_inputs_4_ready,
  input  wire [31:0]   io_inputs_4_payload_row,
  input  wire [31:0]   io_inputs_4_payload_col,
  input  wire [15:0]   io_inputs_4_payload_value,
  input  wire [15:0]   io_inputs_4_payload_task,
  input  wire          io_inputs_4_payload_last,
  input  wire          io_inputs_5_valid,
  output wire          io_inputs_5_ready,
  input  wire [31:0]   io_inputs_5_payload_row,
  input  wire [31:0]   io_inputs_5_payload_col,
  input  wire [15:0]   io_inputs_5_payload_value,
  input  wire [15:0]   io_inputs_5_payload_task,
  input  wire          io_inputs_5_payload_last,
  input  wire          io_inputs_6_valid,
  output wire          io_inputs_6_ready,
  input  wire [31:0]   io_inputs_6_payload_row,
  input  wire [31:0]   io_inputs_6_payload_col,
  input  wire [15:0]   io_inputs_6_payload_value,
  input  wire [15:0]   io_inputs_6_payload_task,
  input  wire          io_inputs_6_payload_last,
  input  wire          io_inputs_7_valid,
  output wire          io_inputs_7_ready,
  input  wire [31:0]   io_inputs_7_payload_row,
  input  wire [31:0]   io_inputs_7_payload_col,
  input  wire [15:0]   io_inputs_7_payload_value,
  input  wire [15:0]   io_inputs_7_payload_task,
  input  wire          io_inputs_7_payload_last,
  input  wire          io_start,
  input  wire [7:0]    io_inputComplete,
  output wire          io_output_valid,
  input  wire          io_output_ready,
  output wire [31:0]   io_output_payload_row,
  output wire [31:0]   io_output_payload_col,
  output wire [15:0]   io_output_payload_value,
  output wire [15:0]   io_output_payload_task,
  output wire          io_output_payload_last,
  output wire          io_done,
  output wire          io_idle,
  input  wire          clk,
  input  wire          reset
);

  wire                comparator_io_input_valid;
  wire                accumulator_1_io_start;
  wire                comparator_io_input_ready;
  wire                comparator_io_output_valid;
  wire       [31:0]   comparator_io_output_payload_element_row;
  wire       [31:0]   comparator_io_output_payload_element_col;
  wire       [15:0]   comparator_io_output_payload_element_value;
  wire       [15:0]   comparator_io_output_payload_element_task;
  wire                comparator_io_output_payload_element_last;
  wire       [2:0]    comparator_io_output_payload_winnerIndex;
  wire                accumulator_1_io_input_ready;
  wire                accumulator_1_io_output_valid;
  wire       [31:0]   accumulator_1_io_output_payload_row;
  wire       [31:0]   accumulator_1_io_output_payload_col;
  wire       [15:0]   accumulator_1_io_output_payload_value;
  wire       [15:0]   accumulator_1_io_output_payload_task;
  wire                accumulator_1_io_output_payload_last;
  wire                accumulator_1_io_done;
  wire                accumulator_1_io_idle;
  reg                 activeReg;
  reg        [31:0]   headSlots_0_row;
  reg        [31:0]   headSlots_0_col;
  reg        [15:0]   headSlots_0_value;
  reg        [15:0]   headSlots_0_task;
  reg                 headSlots_0_last;
  reg        [31:0]   headSlots_1_row;
  reg        [31:0]   headSlots_1_col;
  reg        [15:0]   headSlots_1_value;
  reg        [15:0]   headSlots_1_task;
  reg                 headSlots_1_last;
  reg        [31:0]   headSlots_2_row;
  reg        [31:0]   headSlots_2_col;
  reg        [15:0]   headSlots_2_value;
  reg        [15:0]   headSlots_2_task;
  reg                 headSlots_2_last;
  reg        [31:0]   headSlots_3_row;
  reg        [31:0]   headSlots_3_col;
  reg        [15:0]   headSlots_3_value;
  reg        [15:0]   headSlots_3_task;
  reg                 headSlots_3_last;
  reg        [31:0]   headSlots_4_row;
  reg        [31:0]   headSlots_4_col;
  reg        [15:0]   headSlots_4_value;
  reg        [15:0]   headSlots_4_task;
  reg                 headSlots_4_last;
  reg        [31:0]   headSlots_5_row;
  reg        [31:0]   headSlots_5_col;
  reg        [15:0]   headSlots_5_value;
  reg        [15:0]   headSlots_5_task;
  reg                 headSlots_5_last;
  reg        [31:0]   headSlots_6_row;
  reg        [31:0]   headSlots_6_col;
  reg        [15:0]   headSlots_6_value;
  reg        [15:0]   headSlots_6_task;
  reg                 headSlots_6_last;
  reg        [31:0]   headSlots_7_row;
  reg        [31:0]   headSlots_7_col;
  reg        [15:0]   headSlots_7_value;
  reg        [15:0]   headSlots_7_task;
  reg                 headSlots_7_last;
  reg        [7:0]    headValidReg;
  reg        [7:0]    streamEndedReg;
  reg                 winnerPendingReg;
  wire                allUnfinishedHaveHead;
  wire                io_inputs_0_fire;
  wire                io_output_fire;
  wire                when_Ape_l62;
  wire                io_inputs_1_fire;
  wire                when_Ape_l62_1;
  wire                io_inputs_2_fire;
  wire                when_Ape_l62_2;
  wire                io_inputs_3_fire;
  wire                when_Ape_l62_3;
  wire                io_inputs_4_fire;
  wire                when_Ape_l62_4;
  wire                io_inputs_5_fire;
  wire                when_Ape_l62_5;
  wire                io_inputs_6_fire;
  wire                when_Ape_l62_6;
  wire                io_inputs_7_fire;
  wire                when_Ape_l62_7;
  wire                io_input_fire;
  wire                allStreamsDrained;

  ComparatorTree comparator (
    .io_input_valid                  (comparator_io_input_valid                       ), //i
    .io_input_ready                  (comparator_io_input_ready                       ), //o
    .io_input_payload_items_0_row    (headSlots_0_row[31:0]                           ), //i
    .io_input_payload_items_0_col    (headSlots_0_col[31:0]                           ), //i
    .io_input_payload_items_0_value  (headSlots_0_value[15:0]                         ), //i
    .io_input_payload_items_0_task   (headSlots_0_task[15:0]                          ), //i
    .io_input_payload_items_0_last   (headSlots_0_last                                ), //i
    .io_input_payload_items_1_row    (headSlots_1_row[31:0]                           ), //i
    .io_input_payload_items_1_col    (headSlots_1_col[31:0]                           ), //i
    .io_input_payload_items_1_value  (headSlots_1_value[15:0]                         ), //i
    .io_input_payload_items_1_task   (headSlots_1_task[15:0]                          ), //i
    .io_input_payload_items_1_last   (headSlots_1_last                                ), //i
    .io_input_payload_items_2_row    (headSlots_2_row[31:0]                           ), //i
    .io_input_payload_items_2_col    (headSlots_2_col[31:0]                           ), //i
    .io_input_payload_items_2_value  (headSlots_2_value[15:0]                         ), //i
    .io_input_payload_items_2_task   (headSlots_2_task[15:0]                          ), //i
    .io_input_payload_items_2_last   (headSlots_2_last                                ), //i
    .io_input_payload_items_3_row    (headSlots_3_row[31:0]                           ), //i
    .io_input_payload_items_3_col    (headSlots_3_col[31:0]                           ), //i
    .io_input_payload_items_3_value  (headSlots_3_value[15:0]                         ), //i
    .io_input_payload_items_3_task   (headSlots_3_task[15:0]                          ), //i
    .io_input_payload_items_3_last   (headSlots_3_last                                ), //i
    .io_input_payload_items_4_row    (headSlots_4_row[31:0]                           ), //i
    .io_input_payload_items_4_col    (headSlots_4_col[31:0]                           ), //i
    .io_input_payload_items_4_value  (headSlots_4_value[15:0]                         ), //i
    .io_input_payload_items_4_task   (headSlots_4_task[15:0]                          ), //i
    .io_input_payload_items_4_last   (headSlots_4_last                                ), //i
    .io_input_payload_items_5_row    (headSlots_5_row[31:0]                           ), //i
    .io_input_payload_items_5_col    (headSlots_5_col[31:0]                           ), //i
    .io_input_payload_items_5_value  (headSlots_5_value[15:0]                         ), //i
    .io_input_payload_items_5_task   (headSlots_5_task[15:0]                          ), //i
    .io_input_payload_items_5_last   (headSlots_5_last                                ), //i
    .io_input_payload_items_6_row    (headSlots_6_row[31:0]                           ), //i
    .io_input_payload_items_6_col    (headSlots_6_col[31:0]                           ), //i
    .io_input_payload_items_6_value  (headSlots_6_value[15:0]                         ), //i
    .io_input_payload_items_6_task   (headSlots_6_task[15:0]                          ), //i
    .io_input_payload_items_6_last   (headSlots_6_last                                ), //i
    .io_input_payload_items_7_row    (headSlots_7_row[31:0]                           ), //i
    .io_input_payload_items_7_col    (headSlots_7_col[31:0]                           ), //i
    .io_input_payload_items_7_value  (headSlots_7_value[15:0]                         ), //i
    .io_input_payload_items_7_task   (headSlots_7_task[15:0]                          ), //i
    .io_input_payload_items_7_last   (headSlots_7_last                                ), //i
    .io_input_payload_mask           (headValidReg[7:0]                               ), //i
    .io_output_valid                 (comparator_io_output_valid                      ), //o
    .io_output_ready                 (accumulator_1_io_input_ready                    ), //i
    .io_output_payload_element_row   (comparator_io_output_payload_element_row[31:0]  ), //o
    .io_output_payload_element_col   (comparator_io_output_payload_element_col[31:0]  ), //o
    .io_output_payload_element_value (comparator_io_output_payload_element_value[15:0]), //o
    .io_output_payload_element_task  (comparator_io_output_payload_element_task[15:0] ), //o
    .io_output_payload_element_last  (comparator_io_output_payload_element_last       ), //o
    .io_output_payload_winnerIndex   (comparator_io_output_payload_winnerIndex[2:0]   ), //o
    .clk                             (clk                                             ), //i
    .reset                           (reset                                           )  //i
  );
  Accumulator accumulator_1 (
    .io_input_valid          (comparator_io_output_valid                      ), //i
    .io_input_ready          (accumulator_1_io_input_ready                    ), //o
    .io_input_payload_row    (comparator_io_output_payload_element_row[31:0]  ), //i
    .io_input_payload_col    (comparator_io_output_payload_element_col[31:0]  ), //i
    .io_input_payload_value  (comparator_io_output_payload_element_value[15:0]), //i
    .io_input_payload_task   (comparator_io_output_payload_element_task[15:0] ), //i
    .io_input_payload_last   (1'b0                                            ), //i
    .io_output_valid         (accumulator_1_io_output_valid                   ), //o
    .io_output_ready         (io_output_ready                                 ), //i
    .io_output_payload_row   (accumulator_1_io_output_payload_row[31:0]       ), //o
    .io_output_payload_col   (accumulator_1_io_output_payload_col[31:0]       ), //o
    .io_output_payload_value (accumulator_1_io_output_payload_value[15:0]     ), //o
    .io_output_payload_task  (accumulator_1_io_output_payload_task[15:0]      ), //o
    .io_output_payload_last  (accumulator_1_io_output_payload_last            ), //o
    .io_start                (accumulator_1_io_start                          ), //i
    .io_flush                (allStreamsDrained                               ), //i
    .io_done                 (accumulator_1_io_done                           ), //o
    .io_idle                 (accumulator_1_io_idle                           ), //o
    .clk                     (clk                                             ), //i
    .reset                   (reset                                           )  //i
  );
  assign allUnfinishedHaveHead = (&(headValidReg | streamEndedReg));
  assign comparator_io_input_valid = (((activeReg && allUnfinishedHaveHead) && (|headValidReg)) && (! winnerPendingReg));
  assign io_inputs_0_ready = ((activeReg && (! headValidReg[0])) && (! streamEndedReg[0]));
  assign io_inputs_0_fire = (io_inputs_0_valid && io_inputs_0_ready);
  assign io_output_fire = (comparator_io_output_valid && accumulator_1_io_input_ready);
  assign when_Ape_l62 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b000));
  assign io_inputs_1_ready = ((activeReg && (! headValidReg[1])) && (! streamEndedReg[1]));
  assign io_inputs_1_fire = (io_inputs_1_valid && io_inputs_1_ready);
  assign when_Ape_l62_1 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b001));
  assign io_inputs_2_ready = ((activeReg && (! headValidReg[2])) && (! streamEndedReg[2]));
  assign io_inputs_2_fire = (io_inputs_2_valid && io_inputs_2_ready);
  assign when_Ape_l62_2 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b010));
  assign io_inputs_3_ready = ((activeReg && (! headValidReg[3])) && (! streamEndedReg[3]));
  assign io_inputs_3_fire = (io_inputs_3_valid && io_inputs_3_ready);
  assign when_Ape_l62_3 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b011));
  assign io_inputs_4_ready = ((activeReg && (! headValidReg[4])) && (! streamEndedReg[4]));
  assign io_inputs_4_fire = (io_inputs_4_valid && io_inputs_4_ready);
  assign when_Ape_l62_4 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b100));
  assign io_inputs_5_ready = ((activeReg && (! headValidReg[5])) && (! streamEndedReg[5]));
  assign io_inputs_5_fire = (io_inputs_5_valid && io_inputs_5_ready);
  assign when_Ape_l62_5 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b101));
  assign io_inputs_6_ready = ((activeReg && (! headValidReg[6])) && (! streamEndedReg[6]));
  assign io_inputs_6_fire = (io_inputs_6_valid && io_inputs_6_ready);
  assign when_Ape_l62_6 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b110));
  assign io_inputs_7_ready = ((activeReg && (! headValidReg[7])) && (! streamEndedReg[7]));
  assign io_inputs_7_fire = (io_inputs_7_valid && io_inputs_7_ready);
  assign when_Ape_l62_7 = (io_output_fire && (comparator_io_output_payload_winnerIndex == 3'b111));
  assign io_input_fire = (comparator_io_input_valid && comparator_io_input_ready);
  assign allStreamsDrained = ((((activeReg && (&streamEndedReg)) && (! (|headValidReg))) && (! winnerPendingReg)) && (! comparator_io_output_valid));
  assign accumulator_1_io_start = ((io_start && (! activeReg)) && accumulator_1_io_idle);
  assign io_output_valid = accumulator_1_io_output_valid;
  assign io_output_payload_row = accumulator_1_io_output_payload_row;
  assign io_output_payload_col = accumulator_1_io_output_payload_col;
  assign io_output_payload_value = accumulator_1_io_output_payload_value;
  assign io_output_payload_task = accumulator_1_io_output_payload_task;
  assign io_output_payload_last = accumulator_1_io_output_payload_last;
  assign io_done = (activeReg && accumulator_1_io_done);
  assign io_idle = ((! activeReg) && accumulator_1_io_idle);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      activeReg <= 1'b0;
      headValidReg <= 8'h0;
      streamEndedReg <= 8'h0;
      winnerPendingReg <= 1'b0;
    end else begin
      if(activeReg) begin
        streamEndedReg <= (streamEndedReg | io_inputComplete);
      end
      if(io_inputs_0_fire) begin
        headValidReg[0] <= 1'b1;
        if(io_inputs_0_payload_last) begin
          streamEndedReg[0] <= 1'b1;
        end
      end
      if(when_Ape_l62) begin
        headValidReg[0] <= 1'b0;
      end
      if(io_inputs_1_fire) begin
        headValidReg[1] <= 1'b1;
        if(io_inputs_1_payload_last) begin
          streamEndedReg[1] <= 1'b1;
        end
      end
      if(when_Ape_l62_1) begin
        headValidReg[1] <= 1'b0;
      end
      if(io_inputs_2_fire) begin
        headValidReg[2] <= 1'b1;
        if(io_inputs_2_payload_last) begin
          streamEndedReg[2] <= 1'b1;
        end
      end
      if(when_Ape_l62_2) begin
        headValidReg[2] <= 1'b0;
      end
      if(io_inputs_3_fire) begin
        headValidReg[3] <= 1'b1;
        if(io_inputs_3_payload_last) begin
          streamEndedReg[3] <= 1'b1;
        end
      end
      if(when_Ape_l62_3) begin
        headValidReg[3] <= 1'b0;
      end
      if(io_inputs_4_fire) begin
        headValidReg[4] <= 1'b1;
        if(io_inputs_4_payload_last) begin
          streamEndedReg[4] <= 1'b1;
        end
      end
      if(when_Ape_l62_4) begin
        headValidReg[4] <= 1'b0;
      end
      if(io_inputs_5_fire) begin
        headValidReg[5] <= 1'b1;
        if(io_inputs_5_payload_last) begin
          streamEndedReg[5] <= 1'b1;
        end
      end
      if(when_Ape_l62_5) begin
        headValidReg[5] <= 1'b0;
      end
      if(io_inputs_6_fire) begin
        headValidReg[6] <= 1'b1;
        if(io_inputs_6_payload_last) begin
          streamEndedReg[6] <= 1'b1;
        end
      end
      if(when_Ape_l62_6) begin
        headValidReg[6] <= 1'b0;
      end
      if(io_inputs_7_fire) begin
        headValidReg[7] <= 1'b1;
        if(io_inputs_7_payload_last) begin
          streamEndedReg[7] <= 1'b1;
        end
      end
      if(when_Ape_l62_7) begin
        headValidReg[7] <= 1'b0;
      end
      if(io_input_fire) begin
        winnerPendingReg <= 1'b1;
      end
      if(io_output_fire) begin
        winnerPendingReg <= 1'b0;
      end
      if(io_done) begin
        activeReg <= 1'b0;
      end
      if(io_start) begin
        `ifndef SYNTHESIS
          `ifdef FORMAL
            assert(io_idle); // Ape.scala:L94
          `else
            if(!io_idle) begin
              $display("FAILURE APE 启动时必须处于完全空闲状态"); // Ape.scala:L94
              $finish;
            end
          `endif
        `endif
        activeReg <= 1'b1;
        headValidReg <= 8'h0;
        streamEndedReg <= io_inputComplete;
        winnerPendingReg <= 1'b0;
      end
    end
  end

  always @(posedge clk) begin
    if(io_inputs_0_fire) begin
      headSlots_0_row <= io_inputs_0_payload_row;
      headSlots_0_col <= io_inputs_0_payload_col;
      headSlots_0_value <= io_inputs_0_payload_value;
      headSlots_0_task <= io_inputs_0_payload_task;
      headSlots_0_last <= io_inputs_0_payload_last;
    end
    if(io_inputs_1_fire) begin
      headSlots_1_row <= io_inputs_1_payload_row;
      headSlots_1_col <= io_inputs_1_payload_col;
      headSlots_1_value <= io_inputs_1_payload_value;
      headSlots_1_task <= io_inputs_1_payload_task;
      headSlots_1_last <= io_inputs_1_payload_last;
    end
    if(io_inputs_2_fire) begin
      headSlots_2_row <= io_inputs_2_payload_row;
      headSlots_2_col <= io_inputs_2_payload_col;
      headSlots_2_value <= io_inputs_2_payload_value;
      headSlots_2_task <= io_inputs_2_payload_task;
      headSlots_2_last <= io_inputs_2_payload_last;
    end
    if(io_inputs_3_fire) begin
      headSlots_3_row <= io_inputs_3_payload_row;
      headSlots_3_col <= io_inputs_3_payload_col;
      headSlots_3_value <= io_inputs_3_payload_value;
      headSlots_3_task <= io_inputs_3_payload_task;
      headSlots_3_last <= io_inputs_3_payload_last;
    end
    if(io_inputs_4_fire) begin
      headSlots_4_row <= io_inputs_4_payload_row;
      headSlots_4_col <= io_inputs_4_payload_col;
      headSlots_4_value <= io_inputs_4_payload_value;
      headSlots_4_task <= io_inputs_4_payload_task;
      headSlots_4_last <= io_inputs_4_payload_last;
    end
    if(io_inputs_5_fire) begin
      headSlots_5_row <= io_inputs_5_payload_row;
      headSlots_5_col <= io_inputs_5_payload_col;
      headSlots_5_value <= io_inputs_5_payload_value;
      headSlots_5_task <= io_inputs_5_payload_task;
      headSlots_5_last <= io_inputs_5_payload_last;
    end
    if(io_inputs_6_fire) begin
      headSlots_6_row <= io_inputs_6_payload_row;
      headSlots_6_col <= io_inputs_6_payload_col;
      headSlots_6_value <= io_inputs_6_payload_value;
      headSlots_6_task <= io_inputs_6_payload_task;
      headSlots_6_last <= io_inputs_6_payload_last;
    end
    if(io_inputs_7_fire) begin
      headSlots_7_row <= io_inputs_7_payload_row;
      headSlots_7_col <= io_inputs_7_payload_col;
      headSlots_7_value <= io_inputs_7_payload_value;
      headSlots_7_task <= io_inputs_7_payload_task;
      headSlots_7_last <= io_inputs_7_payload_last;
    end
  end


endmodule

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
  wire                bfAdder_io_output_fire;
  wire                io_output_fire;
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
  assign bfAdder_io_output_fire = (bfAdder_io_output_valid && bfAdder_io_output_ready);
  assign io_output_fire = (io_output_valid && io_output_ready);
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
          if(bfAdder_io_output_fire) begin
            stateReg <= AccState_HOLD_CURRENT;
          end
        end
        default : begin
          if(io_output_fire) begin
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
        if(bfAdder_io_output_fire) begin
          currentElemReg_value <= bfAdder_io_output_payload;
        end
      end
      default : begin
        if(io_output_fire) begin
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
