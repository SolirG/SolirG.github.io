// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : DualPeekFifo

`timescale 1ns/1ps

module DualPeekFifo (
  input  wire          io_push_valid,
  output wire          io_push_ready,
  input  wire [15:0]   io_push_payload,
  output wire [15:0]   io_candidates_items_0,
  output wire [15:0]   io_candidates_items_1,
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
  wire       [15:0]   bank0_io_pop_payload;
  wire       [1:0]    bank0_io_occupancy;
  wire       [1:0]    bank0_io_availability;
  wire                bank1_io_push_ready;
  wire                bank1_io_pop_valid;
  wire       [15:0]   bank1_io_pop_payload;
  wire       [1:0]    bank1_io_occupancy;
  wire       [1:0]    bank1_io_availability;
  wire       [2:0]    _zz_io_occupancy;
  wire       [2:0]    _zz_io_occupancy_1;
  reg                 pushToBank1Reg;
  reg                 popFromBank1Reg;
  wire                io_push_fire;
  wire                firstValid;
  wire                secondValid;
  wire       [15:0]   firstPayload;
  wire       [15:0]   secondPayload;
  wire                popOne;
  wire                popTwo;

  assign _zz_io_occupancy = {1'd0, bank0_io_occupancy};
  assign _zz_io_occupancy_1 = {1'd0, bank1_io_occupancy};
  StreamFifo bank0 (
    .io_push_valid   (bank0_io_push_valid       ), //i
    .io_push_ready   (bank0_io_push_ready       ), //o
    .io_push_payload (io_push_payload[15:0]     ), //i
    .io_pop_valid    (bank0_io_pop_valid        ), //o
    .io_pop_ready    (bank0_io_pop_ready        ), //i
    .io_pop_payload  (bank0_io_pop_payload[15:0]), //o
    .io_flush        (io_flush                  ), //i
    .io_occupancy    (bank0_io_occupancy[1:0]   ), //o
    .io_availability (bank0_io_availability[1:0]), //o
    .clk             (clk                       ), //i
    .reset           (reset                     )  //i
  );
  StreamFifo bank1 (
    .io_push_valid   (bank1_io_push_valid       ), //i
    .io_push_ready   (bank1_io_push_ready       ), //o
    .io_push_payload (io_push_payload[15:0]     ), //i
    .io_pop_valid    (bank1_io_pop_valid        ), //o
    .io_pop_ready    (bank1_io_pop_ready        ), //i
    .io_pop_payload  (bank1_io_pop_payload[15:0]), //o
    .io_flush        (io_flush                  ), //i
    .io_occupancy    (bank1_io_occupancy[1:0]   ), //o
    .io_availability (bank1_io_availability[1:0]), //o
    .clk             (clk                       ), //i
    .reset           (reset                     )  //i
  );
  assign bank0_io_push_valid = (io_push_valid && (! pushToBank1Reg));
  assign bank1_io_push_valid = (io_push_valid && pushToBank1Reg);
  assign io_push_ready = (pushToBank1Reg ? bank1_io_push_ready : bank0_io_push_ready);
  assign io_push_fire = (io_push_valid && io_push_ready);
  assign firstValid = (popFromBank1Reg ? bank1_io_pop_valid : bank0_io_pop_valid);
  assign secondValid = (popFromBank1Reg ? bank0_io_pop_valid : bank1_io_pop_valid);
  assign firstPayload = (popFromBank1Reg ? bank1_io_pop_payload : bank0_io_pop_payload);
  assign secondPayload = (popFromBank1Reg ? bank0_io_pop_payload : bank1_io_pop_payload);
  assign io_candidates_items_0 = firstPayload;
  assign io_candidates_items_1 = secondPayload;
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
  input  wire [15:0]   io_push_payload,
  output wire          io_pop_valid,
  input  wire          io_pop_ready,
  output wire [15:0]   io_pop_payload,
  input  wire          io_flush,
  output wire [1:0]    io_occupancy,
  output wire [1:0]    io_availability,
  input  wire          clk,
  input  wire          reset
);

  wire       [0:0]    _zz__zz_1;
  reg        [15:0]   _zz_logic_pop_async_readed;
  reg        [15:0]   logic_vec_0;
  reg        [15:0]   logic_vec_1;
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
  wire                logic_pop_addressGen_valid;
  wire                logic_pop_addressGen_ready;
  wire       [0:0]    logic_pop_addressGen_payload;
  wire                logic_pop_addressGen_fire;
  wire       [15:0]   logic_pop_async_readed;
  wire                logic_pop_addressGen_translated_valid;
  wire                logic_pop_addressGen_translated_ready;
  wire       [15:0]   logic_pop_addressGen_translated_payload;

  assign _zz__zz_1 = logic_ptr_push[0:0];
  always @(*) begin
    case(logic_pop_addressGen_payload)
      1'b0 : _zz_logic_pop_async_readed = logic_vec_0;
      default : _zz_logic_pop_async_readed = logic_vec_1;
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
  assign logic_pop_addressGen_valid = (! logic_ptr_empty);
  assign logic_pop_addressGen_payload = logic_ptr_pop[0:0];
  assign logic_pop_addressGen_fire = (logic_pop_addressGen_valid && logic_pop_addressGen_ready);
  assign logic_ptr_doPop = logic_pop_addressGen_fire;
  assign logic_pop_async_readed = _zz_logic_pop_async_readed;
  assign logic_pop_addressGen_translated_valid = logic_pop_addressGen_valid;
  assign logic_pop_addressGen_ready = logic_pop_addressGen_translated_ready;
  assign logic_pop_addressGen_translated_payload = logic_pop_async_readed;
  assign io_pop_valid = logic_pop_addressGen_translated_valid;
  assign logic_pop_addressGen_translated_ready = io_pop_ready;
  assign io_pop_payload = logic_pop_addressGen_translated_payload;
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
      if(_zz_1[0]) begin
        logic_vec_0 <= io_push_payload;
      end
      if(_zz_1[1]) begin
        logic_vec_1 <= io_push_payload;
      end
    end
  end


endmodule
