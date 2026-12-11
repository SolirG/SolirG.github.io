// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : PQueue

`timescale 1ns/1ps

module PQueue (
  input  wire          io_start,
  input  wire          io_producerComplete,
  input  wire          io_push_valid,
  output wire          io_push_ready,
  input  wire [31:0]   io_push_payload_row,
  input  wire [31:0]   io_push_payload_col,
  input  wire [15:0]   io_push_payload_value,
  input  wire [15:0]   io_push_payload_task,
  input  wire          io_push_payload_last,
  input  wire          io_thresholdKnown,
  input  wire [32:0]   io_threshold,
  output wire          io_pop_valid,
  input  wire          io_pop_ready,
  output wire [31:0]   io_pop_payload_items_0_row,
  output wire [31:0]   io_pop_payload_items_0_col,
  output wire [15:0]   io_pop_payload_items_0_value,
  output wire [15:0]   io_pop_payload_items_0_task,
  output wire          io_pop_payload_items_0_last,
  output reg  [31:0]   io_pop_payload_items_1_row,
  output reg  [31:0]   io_pop_payload_items_1_col,
  output reg  [15:0]   io_pop_payload_items_1_value,
  output reg  [15:0]   io_pop_payload_items_1_task,
  output reg           io_pop_payload_items_1_last,
  output wire [1:0]    io_pop_payload_mask,
  output wire [3:0]    io_occupancy,
  output wire          io_boundKnown,
  output reg  [32:0]   io_bound,
  output wire          io_started,
  output wire          io_complete,
  input  wire          clk,
  input  wire          reset
);

  reg        [31:0]   _zz_slot0_row;
  reg        [31:0]   _zz_slot0_col;
  reg        [15:0]   _zz_slot0_value;
  reg        [15:0]   _zz_slot0_task;
  reg                 _zz_slot0_last;
  reg        [31:0]   _zz_slot1_row_1;
  reg        [31:0]   _zz_slot1_col;
  reg        [15:0]   _zz_slot1_value;
  reg        [15:0]   _zz_slot1_task;
  reg                 _zz_slot1_last;
  reg        [31:0]   _zz_slot2_row_1;
  reg        [31:0]   _zz_slot2_col;
  reg        [15:0]   _zz_slot2_value;
  reg        [15:0]   _zz_slot2_task;
  reg                 _zz_slot2_last;
  reg        [31:0]   _zz_tailSlot_row_1;
  reg        [31:0]   _zz_tailSlot_col;
  reg        [15:0]   _zz_tailSlot_value;
  reg        [15:0]   _zz_tailSlot_task;
  reg                 _zz_tailSlot_last;
  wire       [32:0]   _zz_firstCanPop;
  wire       [32:0]   _zz_secondCanPop;
  wire       [2:0]    _zz_rdPtrReg;
  wire       [3:0]    _zz_countReg;
  wire       [3:0]    _zz_countReg_1;
  wire       [0:0]    _zz_countReg_2;
  wire       [32:0]   plusInfinity;
  reg        [31:0]   ram_0_row;
  reg        [31:0]   ram_0_col;
  reg        [15:0]   ram_0_value;
  reg        [15:0]   ram_0_task;
  reg                 ram_0_last;
  reg        [31:0]   ram_1_row;
  reg        [31:0]   ram_1_col;
  reg        [15:0]   ram_1_value;
  reg        [15:0]   ram_1_task;
  reg                 ram_1_last;
  reg        [31:0]   ram_2_row;
  reg        [31:0]   ram_2_col;
  reg        [15:0]   ram_2_value;
  reg        [15:0]   ram_2_task;
  reg                 ram_2_last;
  reg        [31:0]   ram_3_row;
  reg        [31:0]   ram_3_col;
  reg        [15:0]   ram_3_value;
  reg        [15:0]   ram_3_task;
  reg                 ram_3_last;
  reg        [31:0]   ram_4_row;
  reg        [31:0]   ram_4_col;
  reg        [15:0]   ram_4_value;
  reg        [15:0]   ram_4_task;
  reg                 ram_4_last;
  reg        [31:0]   ram_5_row;
  reg        [31:0]   ram_5_col;
  reg        [15:0]   ram_5_value;
  reg        [15:0]   ram_5_task;
  reg                 ram_5_last;
  reg        [31:0]   ram_6_row;
  reg        [31:0]   ram_6_col;
  reg        [15:0]   ram_6_value;
  reg        [15:0]   ram_6_task;
  reg                 ram_6_last;
  reg        [31:0]   ram_7_row;
  reg        [31:0]   ram_7_col;
  reg        [15:0]   ram_7_value;
  reg        [15:0]   ram_7_task;
  reg                 ram_7_last;
  reg        [2:0]    rdPtrReg;
  reg        [2:0]    wrPtrReg;
  reg        [3:0]    countReg;
  reg                 activeReg;
  reg                 doneReg;
  reg                 heldReg;
  reg                 heldSecondReg;
  wire       [31:0]   slot0_row;
  wire       [31:0]   slot0_col;
  wire       [15:0]   slot0_value;
  wire       [15:0]   slot0_task;
  wire                slot0_last;
  wire       [2:0]    _zz_slot1_row;
  wire       [31:0]   slot1_row;
  wire       [31:0]   slot1_col;
  wire       [15:0]   slot1_value;
  wire       [15:0]   slot1_task;
  wire                slot1_last;
  wire       [2:0]    _zz_slot2_row;
  wire       [31:0]   slot2_row;
  wire       [31:0]   slot2_col;
  wire       [15:0]   slot2_value;
  wire       [15:0]   slot2_task;
  wire                slot2_last;
  wire       [2:0]    _zz_tailSlot_row;
  wire       [31:0]   tailSlot_row;
  wire       [31:0]   tailSlot_col;
  wire       [15:0]   tailSlot_value;
  wire       [15:0]   tailSlot_task;
  wire                tailSlot_last;
  wire                when_PQueue_l68;
  wire                when_PQueue_l70;
  wire                when_PQueue_l75;
  wire                firstCanPop;
  wire                secondCanPop;
  wire                popTwoItems;
  wire                when_PQueue_l88;
  reg        [3:0]    popCount;
  wire                io_pop_fire;
  wire                when_PQueue_l107;
  wire                when_PQueue_l111;
  wire                io_push_fire;
  wire       [7:0]    _zz_1;
  wire                _zz_2;
  wire                _zz_3;
  wire                _zz_4;
  wire                _zz_5;
  wire                _zz_6;
  wire                _zz_7;
  wire                _zz_8;
  wire                _zz_9;
  wire                when_PQueue_l122;

  assign _zz_firstCanPop = {1'd0, slot0_col};
  assign _zz_secondCanPop = {1'd0, slot1_col};
  assign _zz_rdPtrReg = popCount[2:0];
  assign _zz_countReg = (countReg - popCount);
  assign _zz_countReg_2 = io_push_fire;
  assign _zz_countReg_1 = {3'd0, _zz_countReg_2};
  always @(*) begin
    case(rdPtrReg)
      3'b000 : begin
        _zz_slot0_row = ram_0_row;
        _zz_slot0_col = ram_0_col;
        _zz_slot0_value = ram_0_value;
        _zz_slot0_task = ram_0_task;
        _zz_slot0_last = ram_0_last;
      end
      3'b001 : begin
        _zz_slot0_row = ram_1_row;
        _zz_slot0_col = ram_1_col;
        _zz_slot0_value = ram_1_value;
        _zz_slot0_task = ram_1_task;
        _zz_slot0_last = ram_1_last;
      end
      3'b010 : begin
        _zz_slot0_row = ram_2_row;
        _zz_slot0_col = ram_2_col;
        _zz_slot0_value = ram_2_value;
        _zz_slot0_task = ram_2_task;
        _zz_slot0_last = ram_2_last;
      end
      3'b011 : begin
        _zz_slot0_row = ram_3_row;
        _zz_slot0_col = ram_3_col;
        _zz_slot0_value = ram_3_value;
        _zz_slot0_task = ram_3_task;
        _zz_slot0_last = ram_3_last;
      end
      3'b100 : begin
        _zz_slot0_row = ram_4_row;
        _zz_slot0_col = ram_4_col;
        _zz_slot0_value = ram_4_value;
        _zz_slot0_task = ram_4_task;
        _zz_slot0_last = ram_4_last;
      end
      3'b101 : begin
        _zz_slot0_row = ram_5_row;
        _zz_slot0_col = ram_5_col;
        _zz_slot0_value = ram_5_value;
        _zz_slot0_task = ram_5_task;
        _zz_slot0_last = ram_5_last;
      end
      3'b110 : begin
        _zz_slot0_row = ram_6_row;
        _zz_slot0_col = ram_6_col;
        _zz_slot0_value = ram_6_value;
        _zz_slot0_task = ram_6_task;
        _zz_slot0_last = ram_6_last;
      end
      default : begin
        _zz_slot0_row = ram_7_row;
        _zz_slot0_col = ram_7_col;
        _zz_slot0_value = ram_7_value;
        _zz_slot0_task = ram_7_task;
        _zz_slot0_last = ram_7_last;
      end
    endcase
  end

  always @(*) begin
    case(_zz_slot1_row)
      3'b000 : begin
        _zz_slot1_row_1 = ram_0_row;
        _zz_slot1_col = ram_0_col;
        _zz_slot1_value = ram_0_value;
        _zz_slot1_task = ram_0_task;
        _zz_slot1_last = ram_0_last;
      end
      3'b001 : begin
        _zz_slot1_row_1 = ram_1_row;
        _zz_slot1_col = ram_1_col;
        _zz_slot1_value = ram_1_value;
        _zz_slot1_task = ram_1_task;
        _zz_slot1_last = ram_1_last;
      end
      3'b010 : begin
        _zz_slot1_row_1 = ram_2_row;
        _zz_slot1_col = ram_2_col;
        _zz_slot1_value = ram_2_value;
        _zz_slot1_task = ram_2_task;
        _zz_slot1_last = ram_2_last;
      end
      3'b011 : begin
        _zz_slot1_row_1 = ram_3_row;
        _zz_slot1_col = ram_3_col;
        _zz_slot1_value = ram_3_value;
        _zz_slot1_task = ram_3_task;
        _zz_slot1_last = ram_3_last;
      end
      3'b100 : begin
        _zz_slot1_row_1 = ram_4_row;
        _zz_slot1_col = ram_4_col;
        _zz_slot1_value = ram_4_value;
        _zz_slot1_task = ram_4_task;
        _zz_slot1_last = ram_4_last;
      end
      3'b101 : begin
        _zz_slot1_row_1 = ram_5_row;
        _zz_slot1_col = ram_5_col;
        _zz_slot1_value = ram_5_value;
        _zz_slot1_task = ram_5_task;
        _zz_slot1_last = ram_5_last;
      end
      3'b110 : begin
        _zz_slot1_row_1 = ram_6_row;
        _zz_slot1_col = ram_6_col;
        _zz_slot1_value = ram_6_value;
        _zz_slot1_task = ram_6_task;
        _zz_slot1_last = ram_6_last;
      end
      default : begin
        _zz_slot1_row_1 = ram_7_row;
        _zz_slot1_col = ram_7_col;
        _zz_slot1_value = ram_7_value;
        _zz_slot1_task = ram_7_task;
        _zz_slot1_last = ram_7_last;
      end
    endcase
  end

  always @(*) begin
    case(_zz_slot2_row)
      3'b000 : begin
        _zz_slot2_row_1 = ram_0_row;
        _zz_slot2_col = ram_0_col;
        _zz_slot2_value = ram_0_value;
        _zz_slot2_task = ram_0_task;
        _zz_slot2_last = ram_0_last;
      end
      3'b001 : begin
        _zz_slot2_row_1 = ram_1_row;
        _zz_slot2_col = ram_1_col;
        _zz_slot2_value = ram_1_value;
        _zz_slot2_task = ram_1_task;
        _zz_slot2_last = ram_1_last;
      end
      3'b010 : begin
        _zz_slot2_row_1 = ram_2_row;
        _zz_slot2_col = ram_2_col;
        _zz_slot2_value = ram_2_value;
        _zz_slot2_task = ram_2_task;
        _zz_slot2_last = ram_2_last;
      end
      3'b011 : begin
        _zz_slot2_row_1 = ram_3_row;
        _zz_slot2_col = ram_3_col;
        _zz_slot2_value = ram_3_value;
        _zz_slot2_task = ram_3_task;
        _zz_slot2_last = ram_3_last;
      end
      3'b100 : begin
        _zz_slot2_row_1 = ram_4_row;
        _zz_slot2_col = ram_4_col;
        _zz_slot2_value = ram_4_value;
        _zz_slot2_task = ram_4_task;
        _zz_slot2_last = ram_4_last;
      end
      3'b101 : begin
        _zz_slot2_row_1 = ram_5_row;
        _zz_slot2_col = ram_5_col;
        _zz_slot2_value = ram_5_value;
        _zz_slot2_task = ram_5_task;
        _zz_slot2_last = ram_5_last;
      end
      3'b110 : begin
        _zz_slot2_row_1 = ram_6_row;
        _zz_slot2_col = ram_6_col;
        _zz_slot2_value = ram_6_value;
        _zz_slot2_task = ram_6_task;
        _zz_slot2_last = ram_6_last;
      end
      default : begin
        _zz_slot2_row_1 = ram_7_row;
        _zz_slot2_col = ram_7_col;
        _zz_slot2_value = ram_7_value;
        _zz_slot2_task = ram_7_task;
        _zz_slot2_last = ram_7_last;
      end
    endcase
  end

  always @(*) begin
    case(_zz_tailSlot_row)
      3'b000 : begin
        _zz_tailSlot_row_1 = ram_0_row;
        _zz_tailSlot_col = ram_0_col;
        _zz_tailSlot_value = ram_0_value;
        _zz_tailSlot_task = ram_0_task;
        _zz_tailSlot_last = ram_0_last;
      end
      3'b001 : begin
        _zz_tailSlot_row_1 = ram_1_row;
        _zz_tailSlot_col = ram_1_col;
        _zz_tailSlot_value = ram_1_value;
        _zz_tailSlot_task = ram_1_task;
        _zz_tailSlot_last = ram_1_last;
      end
      3'b010 : begin
        _zz_tailSlot_row_1 = ram_2_row;
        _zz_tailSlot_col = ram_2_col;
        _zz_tailSlot_value = ram_2_value;
        _zz_tailSlot_task = ram_2_task;
        _zz_tailSlot_last = ram_2_last;
      end
      3'b011 : begin
        _zz_tailSlot_row_1 = ram_3_row;
        _zz_tailSlot_col = ram_3_col;
        _zz_tailSlot_value = ram_3_value;
        _zz_tailSlot_task = ram_3_task;
        _zz_tailSlot_last = ram_3_last;
      end
      3'b100 : begin
        _zz_tailSlot_row_1 = ram_4_row;
        _zz_tailSlot_col = ram_4_col;
        _zz_tailSlot_value = ram_4_value;
        _zz_tailSlot_task = ram_4_task;
        _zz_tailSlot_last = ram_4_last;
      end
      3'b101 : begin
        _zz_tailSlot_row_1 = ram_5_row;
        _zz_tailSlot_col = ram_5_col;
        _zz_tailSlot_value = ram_5_value;
        _zz_tailSlot_task = ram_5_task;
        _zz_tailSlot_last = ram_5_last;
      end
      3'b110 : begin
        _zz_tailSlot_row_1 = ram_6_row;
        _zz_tailSlot_col = ram_6_col;
        _zz_tailSlot_value = ram_6_value;
        _zz_tailSlot_task = ram_6_task;
        _zz_tailSlot_last = ram_6_last;
      end
      default : begin
        _zz_tailSlot_row_1 = ram_7_row;
        _zz_tailSlot_col = ram_7_col;
        _zz_tailSlot_value = ram_7_value;
        _zz_tailSlot_task = ram_7_task;
        _zz_tailSlot_last = ram_7_last;
      end
    endcase
  end

  assign plusInfinity = 33'h100000000;
  assign slot0_row = _zz_slot0_row;
  assign slot0_col = _zz_slot0_col;
  assign slot0_value = _zz_slot0_value;
  assign slot0_task = _zz_slot0_task;
  assign slot0_last = _zz_slot0_last;
  assign _zz_slot1_row = (rdPtrReg + 3'b001);
  assign slot1_row = _zz_slot1_row_1;
  assign slot1_col = _zz_slot1_col;
  assign slot1_value = _zz_slot1_value;
  assign slot1_task = _zz_slot1_task;
  assign slot1_last = _zz_slot1_last;
  assign _zz_slot2_row = (rdPtrReg + 3'b010);
  assign slot2_row = _zz_slot2_row_1;
  assign slot2_col = _zz_slot2_col;
  assign slot2_value = _zz_slot2_value;
  assign slot2_task = _zz_slot2_task;
  assign slot2_last = _zz_slot2_last;
  assign _zz_tailSlot_row = (wrPtrReg - 3'b001);
  assign tailSlot_row = _zz_tailSlot_row_1;
  assign tailSlot_col = _zz_tailSlot_col;
  assign tailSlot_value = _zz_tailSlot_value;
  assign tailSlot_task = _zz_tailSlot_task;
  assign tailSlot_last = _zz_tailSlot_last;
  assign io_occupancy = countReg;
  assign io_started = activeReg;
  assign io_complete = doneReg;
  assign io_boundKnown = (activeReg && ((countReg != 4'b0000) || doneReg));
  always @(*) begin
    io_bound = plusInfinity;
    if(when_PQueue_l68) begin
      io_bound = {1'd0, slot2_col};
    end else begin
      if(when_PQueue_l70) begin
        io_bound = {1'd0, tailSlot_col};
      end
    end
    if(when_PQueue_l75) begin
      io_bound = {1'd0, slot1_col};
    end
  end

  assign when_PQueue_l68 = (4'b0011 <= countReg);
  assign when_PQueue_l70 = ((! doneReg) && (countReg != 4'b0000));
  assign when_PQueue_l75 = ((heldReg && (! heldSecondReg)) && (4'b0010 <= countReg));
  assign firstCanPop = (((activeReg && io_thresholdKnown) && (countReg != 4'b0000)) && (_zz_firstCanPop < io_threshold));
  assign secondCanPop = ((firstCanPop && (4'b0010 <= countReg)) && (_zz_secondCanPop < io_threshold));
  assign popTwoItems = (heldReg ? heldSecondReg : secondCanPop);
  assign io_pop_valid = ((heldReg || firstCanPop) && (! io_start));
  assign io_pop_payload_items_0_row = slot0_row;
  assign io_pop_payload_items_0_col = slot0_col;
  assign io_pop_payload_items_0_value = slot0_value;
  assign io_pop_payload_items_0_task = slot0_task;
  assign io_pop_payload_items_0_last = slot0_last;
  always @(*) begin
    io_pop_payload_items_1_row = slot1_row;
    if(when_PQueue_l88) begin
      io_pop_payload_items_1_row = 32'h0;
    end
  end

  always @(*) begin
    io_pop_payload_items_1_col = slot1_col;
    if(when_PQueue_l88) begin
      io_pop_payload_items_1_col = 32'h0;
    end
  end

  always @(*) begin
    io_pop_payload_items_1_value = slot1_value;
    if(when_PQueue_l88) begin
      io_pop_payload_items_1_value = 16'h0;
    end
  end

  always @(*) begin
    io_pop_payload_items_1_task = slot1_task;
    if(when_PQueue_l88) begin
      io_pop_payload_items_1_task = 16'h0;
    end
  end

  always @(*) begin
    io_pop_payload_items_1_last = slot1_last;
    if(when_PQueue_l88) begin
      io_pop_payload_items_1_last = 1'b0;
    end
  end

  assign when_PQueue_l88 = (! popTwoItems);
  assign io_pop_payload_mask = (popTwoItems ? 2'b11 : 2'b01);
  always @(*) begin
    popCount = 4'b0000;
    if(io_pop_fire) begin
      popCount = (popTwoItems ? 4'b0010 : 4'b0001);
    end
  end

  assign io_pop_fire = (io_pop_valid && io_pop_ready);
  assign io_push_ready = (((activeReg && (! doneReg)) && (! io_start)) && (countReg < 4'b1000));
  assign when_PQueue_l107 = ((io_pop_valid && (! io_pop_ready)) && (! heldReg));
  assign when_PQueue_l111 = (io_pop_fire || io_start);
  assign io_push_fire = (io_push_valid && io_push_ready);
  assign _zz_1 = ({7'd0,1'b1} <<< wrPtrReg);
  assign _zz_2 = _zz_1[0];
  assign _zz_3 = _zz_1[1];
  assign _zz_4 = _zz_1[2];
  assign _zz_5 = _zz_1[3];
  assign _zz_6 = _zz_1[4];
  assign _zz_7 = _zz_1[5];
  assign _zz_8 = _zz_1[6];
  assign _zz_9 = _zz_1[7];
  assign when_PQueue_l122 = (io_producerComplete && activeReg);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      rdPtrReg <= 3'b000;
      wrPtrReg <= 3'b000;
      countReg <= 4'b0000;
      activeReg <= 1'b0;
      doneReg <= 1'b0;
      heldReg <= 1'b0;
      heldSecondReg <= 1'b0;
    end else begin
      if(when_PQueue_l107) begin
        heldReg <= 1'b1;
        heldSecondReg <= secondCanPop;
      end
      if(when_PQueue_l111) begin
        heldReg <= 1'b0;
      end
      if(io_pop_fire) begin
        rdPtrReg <= (rdPtrReg + _zz_rdPtrReg);
      end
      if(io_push_fire) begin
        wrPtrReg <= (wrPtrReg + 3'b001);
      end
      countReg <= (_zz_countReg + _zz_countReg_1);
      if(when_PQueue_l122) begin
        doneReg <= 1'b1;
      end
      if(io_start) begin
        `ifndef SYNTHESIS
          `ifdef FORMAL
            assert((countReg == 4'b0000)); // PQueue.scala:L127
          `else
            if(!(countReg == 4'b0000)) begin
              $display("FAILURE PQueue 启动新任务时队列必须处于空状态"); // PQueue.scala:L127
              $finish;
            end
          `endif
        `endif
        rdPtrReg <= 3'b000;
        wrPtrReg <= 3'b000;
        countReg <= 4'b0000;
        activeReg <= 1'b1;
        doneReg <= io_producerComplete;
        heldReg <= 1'b0;
        heldSecondReg <= 1'b0;
      end
    end
  end

  always @(posedge clk) begin
    if(io_push_fire) begin
      if(_zz_2) begin
        ram_0_row <= io_push_payload_row;
      end
      if(_zz_3) begin
        ram_1_row <= io_push_payload_row;
      end
      if(_zz_4) begin
        ram_2_row <= io_push_payload_row;
      end
      if(_zz_5) begin
        ram_3_row <= io_push_payload_row;
      end
      if(_zz_6) begin
        ram_4_row <= io_push_payload_row;
      end
      if(_zz_7) begin
        ram_5_row <= io_push_payload_row;
      end
      if(_zz_8) begin
        ram_6_row <= io_push_payload_row;
      end
      if(_zz_9) begin
        ram_7_row <= io_push_payload_row;
      end
      if(_zz_2) begin
        ram_0_col <= io_push_payload_col;
      end
      if(_zz_3) begin
        ram_1_col <= io_push_payload_col;
      end
      if(_zz_4) begin
        ram_2_col <= io_push_payload_col;
      end
      if(_zz_5) begin
        ram_3_col <= io_push_payload_col;
      end
      if(_zz_6) begin
        ram_4_col <= io_push_payload_col;
      end
      if(_zz_7) begin
        ram_5_col <= io_push_payload_col;
      end
      if(_zz_8) begin
        ram_6_col <= io_push_payload_col;
      end
      if(_zz_9) begin
        ram_7_col <= io_push_payload_col;
      end
      if(_zz_2) begin
        ram_0_value <= io_push_payload_value;
      end
      if(_zz_3) begin
        ram_1_value <= io_push_payload_value;
      end
      if(_zz_4) begin
        ram_2_value <= io_push_payload_value;
      end
      if(_zz_5) begin
        ram_3_value <= io_push_payload_value;
      end
      if(_zz_6) begin
        ram_4_value <= io_push_payload_value;
      end
      if(_zz_7) begin
        ram_5_value <= io_push_payload_value;
      end
      if(_zz_8) begin
        ram_6_value <= io_push_payload_value;
      end
      if(_zz_9) begin
        ram_7_value <= io_push_payload_value;
      end
      if(_zz_2) begin
        ram_0_task <= io_push_payload_task;
      end
      if(_zz_3) begin
        ram_1_task <= io_push_payload_task;
      end
      if(_zz_4) begin
        ram_2_task <= io_push_payload_task;
      end
      if(_zz_5) begin
        ram_3_task <= io_push_payload_task;
      end
      if(_zz_6) begin
        ram_4_task <= io_push_payload_task;
      end
      if(_zz_7) begin
        ram_5_task <= io_push_payload_task;
      end
      if(_zz_8) begin
        ram_6_task <= io_push_payload_task;
      end
      if(_zz_9) begin
        ram_7_task <= io_push_payload_task;
      end
      if(_zz_2) begin
        ram_0_last <= io_push_payload_last;
      end
      if(_zz_3) begin
        ram_1_last <= io_push_payload_last;
      end
      if(_zz_4) begin
        ram_2_last <= io_push_payload_last;
      end
      if(_zz_5) begin
        ram_3_last <= io_push_payload_last;
      end
      if(_zz_6) begin
        ram_4_last <= io_push_payload_last;
      end
      if(_zz_7) begin
        ram_5_last <= io_push_payload_last;
      end
      if(_zz_8) begin
        ram_6_last <= io_push_payload_last;
      end
      if(_zz_9) begin
        ram_7_last <= io_push_payload_last;
      end
    end
  end


endmodule
