// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : BFetcher

`timescale 1ns/1ps

module BFetcher (
  input  wire          io_start_valid,
  output wire          io_start_ready,
  input  wire [31:0]   io_start_payload_row,
  input  wire [15:0]   io_start_payload_a,
  input  wire [31:0]   io_start_payload_bRow,
  input  wire [63:0]   io_start_payload_bAddress,
  input  wire [31:0]   io_start_payload_bLength,
  input  wire [15:0]   io_start_payload_task,
  output wire          io_cmd_valid,
  input  wire          io_cmd_ready,
  output wire [63:0]   io_cmd_payload_address,
  output wire          io_cmd_payload_write,
  output wire [63:0]   io_cmd_payload_data,
  output wire [15:0]   io_cmd_payload_tag,
  output wire          io_cmd_payload_cacheable,
  output wire          io_cmd_payload_isPsum,
  output wire [63:0]   io_cmd_payload_fiber,
  output wire [31:0]   io_cmd_payload_ownerRow,
  input  wire          io_rsp_valid,
  output wire          io_rsp_ready,
  input  wire [63:0]   io_rsp_payload_data,
  input  wire [15:0]   io_rsp_payload_tag,
  input  wire          io_rsp_payload_error,
  output wire [31:0]   io_candidates_items_0_row,
  output wire [31:0]   io_candidates_items_0_col,
  output wire [15:0]   io_candidates_items_0_value,
  output wire [15:0]   io_candidates_items_0_task,
  output wire          io_candidates_items_0_last,
  output wire [31:0]   io_candidates_items_1_row,
  output wire [31:0]   io_candidates_items_1_col,
  output wire [15:0]   io_candidates_items_1_value,
  output wire [15:0]   io_candidates_items_1_task,
  output wire          io_candidates_items_1_last,
  output wire [1:0]    io_candidates_mask,
  input  wire [1:0]    io_consumeCount,
  output wire [15:0]   io_scalarA,
  output wire          io_completed,
  output wire          io_done_valid,
  output wire [15:0]   io_done_payload,
  output wire          io_busy,
  output wire          io_failed,
  output wire [2:0]    io_occupancy,
  input  wire          clk,
  input  wire          reset
);
  localparam FetchState_IDLE = 2'd0;
  localparam FetchState_READ_CMD = 2'd1;
  localparam FetchState_READ_RSP = 2'd2;

  wire                lookaheadFifo_io_flush;
  wire                lookaheadFifo_io_push_ready;
  wire       [31:0]   lookaheadFifo_io_candidates_items_0_row;
  wire       [31:0]   lookaheadFifo_io_candidates_items_0_col;
  wire       [15:0]   lookaheadFifo_io_candidates_items_0_value;
  wire       [15:0]   lookaheadFifo_io_candidates_items_0_task;
  wire                lookaheadFifo_io_candidates_items_0_last;
  wire       [31:0]   lookaheadFifo_io_candidates_items_1_row;
  wire       [31:0]   lookaheadFifo_io_candidates_items_1_col;
  wire       [15:0]   lookaheadFifo_io_candidates_items_1_value;
  wire       [15:0]   lookaheadFifo_io_candidates_items_1_task;
  wire                lookaheadFifo_io_candidates_items_1_last;
  wire       [1:0]    lookaheadFifo_io_candidates_mask;
  wire       [2:0]    lookaheadFifo_io_occupancy;
  wire       [63:0]   _zz_io_cmd_payload_address;
  wire       [31:0]   _zz_isLastElem;
  reg        [1:0]    stateReg;
  reg        [31:0]   taskReg_row;
  reg        [15:0]   taskReg_a;
  reg        [31:0]   taskReg_bRow;
  reg        [63:0]   taskReg_bAddress;
  reg        [31:0]   taskReg_bLength;
  reg        [15:0]   taskReg_task;
  reg        [31:0]   elemIndexReg;
  reg        [7:0]    tagCounterReg;
  reg        [15:0]   expectedTagReg;
  reg                 fetchDoneReg;
  reg                 failedReg;
  wire                io_start_fire;
  wire       [31:0]   unpackedCol;
  wire       [15:0]   unpackedValue;
  wire                colOverflow;
  wire                rspIsValid;
  wire                isLastElem;
  wire                io_rsp_fire;
  wire                enqueueNow;
  wire                isEmptyStart;
  wire       [1:0]    _zz_stateReg;
  wire                io_cmd_fire;
  wire                when_BFetcher_l117;
  `ifndef SYNTHESIS
  reg [63:0] stateReg_string;
  reg [63:0] _zz_stateReg_string;
  `endif


  assign _zz_io_cmd_payload_address = {32'd0, elemIndexReg};
  assign _zz_isLastElem = (taskReg_bLength - 32'h00000001);
  DualPeekFifo lookaheadFifo (
    .io_push_valid               (enqueueNow                                     ), //i
    .io_push_ready               (lookaheadFifo_io_push_ready                    ), //o
    .io_push_payload_row         (taskReg_row[31:0]                              ), //i
    .io_push_payload_col         (unpackedCol[31:0]                              ), //i
    .io_push_payload_value       (unpackedValue[15:0]                            ), //i
    .io_push_payload_task        (taskReg_task[15:0]                             ), //i
    .io_push_payload_last        (isLastElem                                     ), //i
    .io_candidates_items_0_row   (lookaheadFifo_io_candidates_items_0_row[31:0]  ), //o
    .io_candidates_items_0_col   (lookaheadFifo_io_candidates_items_0_col[31:0]  ), //o
    .io_candidates_items_0_value (lookaheadFifo_io_candidates_items_0_value[15:0]), //o
    .io_candidates_items_0_task  (lookaheadFifo_io_candidates_items_0_task[15:0] ), //o
    .io_candidates_items_0_last  (lookaheadFifo_io_candidates_items_0_last       ), //o
    .io_candidates_items_1_row   (lookaheadFifo_io_candidates_items_1_row[31:0]  ), //o
    .io_candidates_items_1_col   (lookaheadFifo_io_candidates_items_1_col[31:0]  ), //o
    .io_candidates_items_1_value (lookaheadFifo_io_candidates_items_1_value[15:0]), //o
    .io_candidates_items_1_task  (lookaheadFifo_io_candidates_items_1_task[15:0] ), //o
    .io_candidates_items_1_last  (lookaheadFifo_io_candidates_items_1_last       ), //o
    .io_candidates_mask          (lookaheadFifo_io_candidates_mask[1:0]          ), //o
    .io_consumeCount             (io_consumeCount[1:0]                           ), //i
    .io_flush                    (lookaheadFifo_io_flush                         ), //i
    .io_occupancy                (lookaheadFifo_io_occupancy[2:0]                ), //o
    .clk                         (clk                                            ), //i
    .reset                       (reset                                          )  //i
  );
  `ifndef SYNTHESIS
  always @(*) begin
    case(stateReg)
      FetchState_IDLE : stateReg_string = "IDLE    ";
      FetchState_READ_CMD : stateReg_string = "READ_CMD";
      FetchState_READ_RSP : stateReg_string = "READ_RSP";
      default : stateReg_string = "????????";
    endcase
  end
  always @(*) begin
    case(_zz_stateReg)
      FetchState_IDLE : _zz_stateReg_string = "IDLE    ";
      FetchState_READ_CMD : _zz_stateReg_string = "READ_CMD";
      FetchState_READ_RSP : _zz_stateReg_string = "READ_RSP";
      default : _zz_stateReg_string = "????????";
    endcase
  end
  `endif

  assign io_occupancy = lookaheadFifo_io_occupancy;
  assign io_candidates_items_0_row = lookaheadFifo_io_candidates_items_0_row;
  assign io_candidates_items_0_col = lookaheadFifo_io_candidates_items_0_col;
  assign io_candidates_items_0_value = lookaheadFifo_io_candidates_items_0_value;
  assign io_candidates_items_0_task = lookaheadFifo_io_candidates_items_0_task;
  assign io_candidates_items_0_last = lookaheadFifo_io_candidates_items_0_last;
  assign io_candidates_items_1_row = lookaheadFifo_io_candidates_items_1_row;
  assign io_candidates_items_1_col = lookaheadFifo_io_candidates_items_1_col;
  assign io_candidates_items_1_value = lookaheadFifo_io_candidates_items_1_value;
  assign io_candidates_items_1_task = lookaheadFifo_io_candidates_items_1_task;
  assign io_candidates_items_1_last = lookaheadFifo_io_candidates_items_1_last;
  assign io_candidates_mask = lookaheadFifo_io_candidates_mask;
  assign io_scalarA = taskReg_a;
  assign io_completed = fetchDoneReg;
  assign io_failed = failedReg;
  assign io_busy = ((stateReg != FetchState_IDLE) || (lookaheadFifo_io_occupancy != 3'b000));
  assign io_start_ready = (((stateReg == FetchState_IDLE) && (lookaheadFifo_io_occupancy == 3'b000)) && (! failedReg));
  assign io_start_fire = (io_start_valid && io_start_ready);
  assign lookaheadFifo_io_flush = (io_start_fire || failedReg);
  assign io_cmd_valid = (((stateReg == FetchState_READ_CMD) && lookaheadFifo_io_push_ready) && (! failedReg));
  assign io_cmd_payload_address = (taskReg_bAddress + _zz_io_cmd_payload_address);
  assign io_cmd_payload_write = 1'b0;
  assign io_cmd_payload_data = 64'h0;
  assign io_cmd_payload_tag = {8'd0, tagCounterReg};
  assign io_cmd_payload_cacheable = 1'b1;
  assign io_cmd_payload_isPsum = 1'b0;
  assign io_cmd_payload_fiber = {32'd0, taskReg_bRow};
  assign io_cmd_payload_ownerRow = taskReg_row;
  assign io_rsp_ready = (((stateReg == FetchState_READ_RSP) && lookaheadFifo_io_push_ready) && (! failedReg));
  assign unpackedCol = io_rsp_payload_data[63 : 32];
  assign unpackedValue = io_rsp_payload_data[15 : 0];
  assign colOverflow = 1'b0;
  assign rspIsValid = (((! io_rsp_payload_error) && (io_rsp_payload_tag == expectedTagReg)) && (! colOverflow));
  assign isLastElem = (elemIndexReg == _zz_isLastElem);
  assign io_rsp_fire = (io_rsp_valid && io_rsp_ready);
  assign enqueueNow = (io_rsp_fire && rspIsValid);
  assign isEmptyStart = (io_start_fire && (io_start_payload_bLength == 32'h0));
  assign io_done_valid = ((enqueueNow && isLastElem) || isEmptyStart);
  assign io_done_payload = (io_start_fire ? io_start_payload_task : taskReg_task);
  assign _zz_stateReg = ((io_start_payload_bLength == 32'h0) ? FetchState_IDLE : FetchState_READ_CMD);
  assign io_cmd_fire = (io_cmd_valid && io_cmd_ready);
  assign when_BFetcher_l117 = (! rspIsValid);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      stateReg <= FetchState_IDLE;
      elemIndexReg <= 32'h0;
      tagCounterReg <= 8'h0;
      expectedTagReg <= 16'h0;
      fetchDoneReg <= 1'b0;
      failedReg <= 1'b0;
    end else begin
      if(io_start_fire) begin
        elemIndexReg <= 32'h0;
        fetchDoneReg <= (io_start_payload_bLength == 32'h0);
        stateReg <= _zz_stateReg;
      end
      if(io_cmd_fire) begin
        expectedTagReg <= {8'd0, tagCounterReg};
        tagCounterReg <= (tagCounterReg + 8'h01);
        stateReg <= FetchState_READ_RSP;
      end
      if(io_rsp_fire) begin
        if(when_BFetcher_l117) begin
          failedReg <= 1'b1;
          stateReg <= FetchState_IDLE;
        end else begin
          if(isLastElem) begin
            fetchDoneReg <= 1'b1;
            stateReg <= FetchState_IDLE;
          end else begin
            elemIndexReg <= (elemIndexReg + 32'h00000001);
            stateReg <= FetchState_READ_CMD;
          end
        end
      end
    end
  end

  always @(posedge clk) begin
    if(io_start_fire) begin
      taskReg_row <= io_start_payload_row;
      taskReg_a <= io_start_payload_a;
      taskReg_bRow <= io_start_payload_bRow;
      taskReg_bAddress <= io_start_payload_bAddress;
      taskReg_bLength <= io_start_payload_bLength;
      taskReg_task <= io_start_payload_task;
    end
  end


endmodule

module DualPeekFifo (
  input  wire          io_push_valid,
  output wire          io_push_ready,
  input  wire [31:0]   io_push_payload_row,
  input  wire [31:0]   io_push_payload_col,
  input  wire [15:0]   io_push_payload_value,
  input  wire [15:0]   io_push_payload_task,
  input  wire          io_push_payload_last,
  output wire [31:0]   io_candidates_items_0_row,
  output wire [31:0]   io_candidates_items_0_col,
  output wire [15:0]   io_candidates_items_0_value,
  output wire [15:0]   io_candidates_items_0_task,
  output wire          io_candidates_items_0_last,
  output wire [31:0]   io_candidates_items_1_row,
  output wire [31:0]   io_candidates_items_1_col,
  output wire [15:0]   io_candidates_items_1_value,
  output wire [15:0]   io_candidates_items_1_task,
  output wire          io_candidates_items_1_last,
  output reg  [1:0]    io_candidates_mask,
  input  wire [1:0]    io_consumeCount,
  input  wire          io_flush,
  output wire [2:0]    io_occupancy,
  input  wire          clk,
  input  wire          reset
);

  wire                bank0_io_push_valid;
  wire                bank0_io_pop_ready;
  wire                bank1_io_push_valid;
  wire                bank1_io_pop_ready;
  wire                bank0_io_push_ready;
  wire                bank0_io_pop_valid;
  wire       [31:0]   bank0_io_pop_payload_row;
  wire       [31:0]   bank0_io_pop_payload_col;
  wire       [15:0]   bank0_io_pop_payload_value;
  wire       [15:0]   bank0_io_pop_payload_task;
  wire                bank0_io_pop_payload_last;
  wire       [1:0]    bank0_io_occupancy;
  wire       [1:0]    bank0_io_availability;
  wire                bank1_io_push_ready;
  wire                bank1_io_pop_valid;
  wire       [31:0]   bank1_io_pop_payload_row;
  wire       [31:0]   bank1_io_pop_payload_col;
  wire       [15:0]   bank1_io_pop_payload_value;
  wire       [15:0]   bank1_io_pop_payload_task;
  wire                bank1_io_pop_payload_last;
  wire       [1:0]    bank1_io_occupancy;
  wire       [1:0]    bank1_io_availability;
  wire       [2:0]    _zz_io_occupancy;
  wire       [2:0]    _zz_io_occupancy_1;
  reg                 pushToBank1Reg;
  reg                 popFromBank1Reg;
  wire                io_push_fire;
  wire                firstValid;
  wire                secondValid;
  wire       [31:0]   firstPayload_row;
  wire       [31:0]   firstPayload_col;
  wire       [15:0]   firstPayload_value;
  wire       [15:0]   firstPayload_task;
  wire                firstPayload_last;
  wire       [31:0]   secondPayload_row;
  wire       [31:0]   secondPayload_col;
  wire       [15:0]   secondPayload_value;
  wire       [15:0]   secondPayload_task;
  wire                secondPayload_last;
  wire                popOne;
  wire                popTwo;

  assign _zz_io_occupancy = {1'd0, bank0_io_occupancy};
  assign _zz_io_occupancy_1 = {1'd0, bank1_io_occupancy};
  StreamFifo bank0 (
    .io_push_valid         (bank0_io_push_valid             ), //i
    .io_push_ready         (bank0_io_push_ready             ), //o
    .io_push_payload_row   (io_push_payload_row[31:0]       ), //i
    .io_push_payload_col   (io_push_payload_col[31:0]       ), //i
    .io_push_payload_value (io_push_payload_value[15:0]     ), //i
    .io_push_payload_task  (io_push_payload_task[15:0]      ), //i
    .io_push_payload_last  (io_push_payload_last            ), //i
    .io_pop_valid          (bank0_io_pop_valid              ), //o
    .io_pop_ready          (bank0_io_pop_ready              ), //i
    .io_pop_payload_row    (bank0_io_pop_payload_row[31:0]  ), //o
    .io_pop_payload_col    (bank0_io_pop_payload_col[31:0]  ), //o
    .io_pop_payload_value  (bank0_io_pop_payload_value[15:0]), //o
    .io_pop_payload_task   (bank0_io_pop_payload_task[15:0] ), //o
    .io_pop_payload_last   (bank0_io_pop_payload_last       ), //o
    .io_flush              (io_flush                        ), //i
    .io_occupancy          (bank0_io_occupancy[1:0]         ), //o
    .io_availability       (bank0_io_availability[1:0]      ), //o
    .clk                   (clk                             ), //i
    .reset                 (reset                           )  //i
  );
  StreamFifo bank1 (
    .io_push_valid         (bank1_io_push_valid             ), //i
    .io_push_ready         (bank1_io_push_ready             ), //o
    .io_push_payload_row   (io_push_payload_row[31:0]       ), //i
    .io_push_payload_col   (io_push_payload_col[31:0]       ), //i
    .io_push_payload_value (io_push_payload_value[15:0]     ), //i
    .io_push_payload_task  (io_push_payload_task[15:0]      ), //i
    .io_push_payload_last  (io_push_payload_last            ), //i
    .io_pop_valid          (bank1_io_pop_valid              ), //o
    .io_pop_ready          (bank1_io_pop_ready              ), //i
    .io_pop_payload_row    (bank1_io_pop_payload_row[31:0]  ), //o
    .io_pop_payload_col    (bank1_io_pop_payload_col[31:0]  ), //o
    .io_pop_payload_value  (bank1_io_pop_payload_value[15:0]), //o
    .io_pop_payload_task   (bank1_io_pop_payload_task[15:0] ), //o
    .io_pop_payload_last   (bank1_io_pop_payload_last       ), //o
    .io_flush              (io_flush                        ), //i
    .io_occupancy          (bank1_io_occupancy[1:0]         ), //o
    .io_availability       (bank1_io_availability[1:0]      ), //o
    .clk                   (clk                             ), //i
    .reset                 (reset                           )  //i
  );
  assign bank0_io_push_valid = (io_push_valid && (! pushToBank1Reg));
  assign bank1_io_push_valid = (io_push_valid && pushToBank1Reg);
  assign io_push_ready = (pushToBank1Reg ? bank1_io_push_ready : bank0_io_push_ready);
  assign io_push_fire = (io_push_valid && io_push_ready);
  assign firstValid = (popFromBank1Reg ? bank1_io_pop_valid : bank0_io_pop_valid);
  assign secondValid = (popFromBank1Reg ? bank0_io_pop_valid : bank1_io_pop_valid);
  assign firstPayload_row = (popFromBank1Reg ? bank1_io_pop_payload_row : bank0_io_pop_payload_row);
  assign firstPayload_col = (popFromBank1Reg ? bank1_io_pop_payload_col : bank0_io_pop_payload_col);
  assign firstPayload_value = (popFromBank1Reg ? bank1_io_pop_payload_value : bank0_io_pop_payload_value);
  assign firstPayload_task = (popFromBank1Reg ? bank1_io_pop_payload_task : bank0_io_pop_payload_task);
  assign firstPayload_last = (popFromBank1Reg ? bank1_io_pop_payload_last : bank0_io_pop_payload_last);
  assign secondPayload_row = (popFromBank1Reg ? bank0_io_pop_payload_row : bank1_io_pop_payload_row);
  assign secondPayload_col = (popFromBank1Reg ? bank0_io_pop_payload_col : bank1_io_pop_payload_col);
  assign secondPayload_value = (popFromBank1Reg ? bank0_io_pop_payload_value : bank1_io_pop_payload_value);
  assign secondPayload_task = (popFromBank1Reg ? bank0_io_pop_payload_task : bank1_io_pop_payload_task);
  assign secondPayload_last = (popFromBank1Reg ? bank0_io_pop_payload_last : bank1_io_pop_payload_last);
  assign io_candidates_items_0_row = firstPayload_row;
  assign io_candidates_items_0_col = firstPayload_col;
  assign io_candidates_items_0_value = firstPayload_value;
  assign io_candidates_items_0_task = firstPayload_task;
  assign io_candidates_items_0_last = firstPayload_last;
  assign io_candidates_items_1_row = secondPayload_row;
  assign io_candidates_items_1_col = secondPayload_col;
  assign io_candidates_items_1_value = secondPayload_value;
  assign io_candidates_items_1_task = secondPayload_task;
  assign io_candidates_items_1_last = secondPayload_last;
  always @(*) begin
    io_candidates_mask[0] = firstValid;
    io_candidates_mask[1] = secondValid;
  end

  assign popOne = ((io_consumeCount == 2'b01) && firstValid);
  assign popTwo = (((io_consumeCount == 2'b10) && firstValid) && secondValid);
  assign bank0_io_pop_ready = (popTwo || (popOne && (! popFromBank1Reg)));
  assign bank1_io_pop_ready = (popTwo || (popOne && popFromBank1Reg));
  assign io_occupancy = (_zz_io_occupancy + _zz_io_occupancy_1);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      pushToBank1Reg <= 1'b0;
      popFromBank1Reg <= 1'b0;
    end else begin
      if(io_push_fire) begin
        pushToBank1Reg <= (! pushToBank1Reg);
      end
      if(popOne) begin
        popFromBank1Reg <= (! popFromBank1Reg);
      end
      if(io_flush) begin
        pushToBank1Reg <= 1'b0;
        popFromBank1Reg <= 1'b0;
      end
    end
  end


endmodule

//StreamFifo_1 replaced by StreamFifo

module StreamFifo (
  input  wire          io_push_valid,
  output wire          io_push_ready,
  input  wire [31:0]   io_push_payload_row,
  input  wire [31:0]   io_push_payload_col,
  input  wire [15:0]   io_push_payload_value,
  input  wire [15:0]   io_push_payload_task,
  input  wire          io_push_payload_last,
  output wire          io_pop_valid,
  input  wire          io_pop_ready,
  output wire [31:0]   io_pop_payload_row,
  output wire [31:0]   io_pop_payload_col,
  output wire [15:0]   io_pop_payload_value,
  output wire [15:0]   io_pop_payload_task,
  output wire          io_pop_payload_last,
  input  wire          io_flush,
  output wire [1:0]    io_occupancy,
  output wire [1:0]    io_availability,
  input  wire          clk,
  input  wire          reset
);

  wire       [0:0]    _zz__zz_1;
  reg        [31:0]   _zz_logic_pop_async_readed_row;
  reg        [31:0]   _zz_logic_pop_async_readed_col;
  reg        [15:0]   _zz_logic_pop_async_readed_value;
  reg        [15:0]   _zz_logic_pop_async_readed_task;
  reg                 _zz_logic_pop_async_readed_last;
  reg        [31:0]   logic_vec_0_row;
  reg        [31:0]   logic_vec_0_col;
  reg        [15:0]   logic_vec_0_value;
  reg        [15:0]   logic_vec_0_task;
  reg                 logic_vec_0_last;
  reg        [31:0]   logic_vec_1_row;
  reg        [31:0]   logic_vec_1_col;
  reg        [15:0]   logic_vec_1_value;
  reg        [15:0]   logic_vec_1_task;
  reg                 logic_vec_1_last;
  wire                logic_ptr_doPush;
  wire                logic_ptr_doPop;
  wire                logic_ptr_full;
  wire                logic_ptr_empty;
  reg        [1:0]    logic_ptr_push;
  reg        [1:0]    logic_ptr_pop;
  wire       [1:0]    logic_ptr_occupancy;
  wire       [1:0]    logic_ptr_popOnIo;
  wire                when_Stream_l1557;
  reg                 logic_ptr_wentUp;
  wire                io_push_fire;
  wire       [1:0]    _zz_1;
  wire                _zz_2;
  wire                _zz_3;
  wire                logic_pop_addressGen_valid;
  wire                logic_pop_addressGen_ready;
  wire       [0:0]    logic_pop_addressGen_payload;
  wire                logic_pop_addressGen_fire;
  wire       [31:0]   logic_pop_async_readed_row;
  wire       [31:0]   logic_pop_async_readed_col;
  wire       [15:0]   logic_pop_async_readed_value;
  wire       [15:0]   logic_pop_async_readed_task;
  wire                logic_pop_async_readed_last;
  wire                logic_pop_addressGen_translated_valid;
  wire                logic_pop_addressGen_translated_ready;
  wire       [31:0]   logic_pop_addressGen_translated_payload_row;
  wire       [31:0]   logic_pop_addressGen_translated_payload_col;
  wire       [15:0]   logic_pop_addressGen_translated_payload_value;
  wire       [15:0]   logic_pop_addressGen_translated_payload_task;
  wire                logic_pop_addressGen_translated_payload_last;

  assign _zz__zz_1 = logic_ptr_push[0:0];
  always @(*) begin
    case(logic_pop_addressGen_payload)
      1'b0 : begin
        _zz_logic_pop_async_readed_row = logic_vec_0_row;
        _zz_logic_pop_async_readed_col = logic_vec_0_col;
        _zz_logic_pop_async_readed_value = logic_vec_0_value;
        _zz_logic_pop_async_readed_task = logic_vec_0_task;
        _zz_logic_pop_async_readed_last = logic_vec_0_last;
      end
      default : begin
        _zz_logic_pop_async_readed_row = logic_vec_1_row;
        _zz_logic_pop_async_readed_col = logic_vec_1_col;
        _zz_logic_pop_async_readed_value = logic_vec_1_value;
        _zz_logic_pop_async_readed_task = logic_vec_1_task;
        _zz_logic_pop_async_readed_last = logic_vec_1_last;
      end
    endcase
  end

  assign when_Stream_l1557 = (logic_ptr_doPush != logic_ptr_doPop);
  assign logic_ptr_full = (((logic_ptr_push ^ logic_ptr_popOnIo) ^ 2'b10) == 2'b00);
  assign logic_ptr_empty = (logic_ptr_push == logic_ptr_pop);
  assign logic_ptr_occupancy = (logic_ptr_push - logic_ptr_popOnIo);
  assign io_push_ready = (! logic_ptr_full);
  assign io_push_fire = (io_push_valid && io_push_ready);
  assign logic_ptr_doPush = io_push_fire;
  assign _zz_1 = ({1'd0,1'b1} <<< _zz__zz_1);
  assign _zz_2 = _zz_1[0];
  assign _zz_3 = _zz_1[1];
  assign logic_pop_addressGen_valid = (! logic_ptr_empty);
  assign logic_pop_addressGen_payload = logic_ptr_pop[0:0];
  assign logic_pop_addressGen_fire = (logic_pop_addressGen_valid && logic_pop_addressGen_ready);
  assign logic_ptr_doPop = logic_pop_addressGen_fire;
  assign logic_pop_async_readed_row = _zz_logic_pop_async_readed_row;
  assign logic_pop_async_readed_col = _zz_logic_pop_async_readed_col;
  assign logic_pop_async_readed_value = _zz_logic_pop_async_readed_value;
  assign logic_pop_async_readed_task = _zz_logic_pop_async_readed_task;
  assign logic_pop_async_readed_last = _zz_logic_pop_async_readed_last;
  assign logic_pop_addressGen_translated_valid = logic_pop_addressGen_valid;
  assign logic_pop_addressGen_ready = logic_pop_addressGen_translated_ready;
  assign logic_pop_addressGen_translated_payload_row = logic_pop_async_readed_row;
  assign logic_pop_addressGen_translated_payload_col = logic_pop_async_readed_col;
  assign logic_pop_addressGen_translated_payload_value = logic_pop_async_readed_value;
  assign logic_pop_addressGen_translated_payload_task = logic_pop_async_readed_task;
  assign logic_pop_addressGen_translated_payload_last = logic_pop_async_readed_last;
  assign io_pop_valid = logic_pop_addressGen_translated_valid;
  assign logic_pop_addressGen_translated_ready = io_pop_ready;
  assign io_pop_payload_row = logic_pop_addressGen_translated_payload_row;
  assign io_pop_payload_col = logic_pop_addressGen_translated_payload_col;
  assign io_pop_payload_value = logic_pop_addressGen_translated_payload_value;
  assign io_pop_payload_task = logic_pop_addressGen_translated_payload_task;
  assign io_pop_payload_last = logic_pop_addressGen_translated_payload_last;
  assign logic_ptr_popOnIo = logic_ptr_pop;
  assign io_occupancy = logic_ptr_occupancy;
  assign io_availability = (2'b10 - logic_ptr_occupancy);
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      logic_ptr_push <= 2'b00;
      logic_ptr_pop <= 2'b00;
      logic_ptr_wentUp <= 1'b0;
    end else begin
      if(when_Stream_l1557) begin
        logic_ptr_wentUp <= logic_ptr_doPush;
      end
      if(io_flush) begin
        logic_ptr_wentUp <= 1'b0;
      end
      if(logic_ptr_doPush) begin
        logic_ptr_push <= (logic_ptr_push + 2'b01);
      end
      if(logic_ptr_doPop) begin
        logic_ptr_pop <= (logic_ptr_pop + 2'b01);
      end
      if(io_flush) begin
        logic_ptr_push <= 2'b00;
        logic_ptr_pop <= 2'b00;
      end
    end
  end

  always @(posedge clk) begin
    if(io_push_fire) begin
      if(_zz_2) begin
        logic_vec_0_row <= io_push_payload_row;
      end
      if(_zz_3) begin
        logic_vec_1_row <= io_push_payload_row;
      end
      if(_zz_2) begin
        logic_vec_0_col <= io_push_payload_col;
      end
      if(_zz_3) begin
        logic_vec_1_col <= io_push_payload_col;
      end
      if(_zz_2) begin
        logic_vec_0_value <= io_push_payload_value;
      end
      if(_zz_3) begin
        logic_vec_1_value <= io_push_payload_value;
      end
      if(_zz_2) begin
        logic_vec_0_task <= io_push_payload_task;
      end
      if(_zz_3) begin
        logic_vec_1_task <= io_push_payload_task;
      end
      if(_zz_2) begin
        logic_vec_0_last <= io_push_payload_last;
      end
      if(_zz_3) begin
        logic_vec_1_last <= io_push_payload_last;
      end
    end
  end


endmodule
