// Generator : SpinalHDL v1.15.0    git head : 05a01af3d3345aa0afcaad8e0186dde13a359db2
// Component : GroupThreshold

`timescale 1ns/1ps

module GroupThreshold (
  input  wire [3:0]    io_beta,
  input  wire [7:0]    io_laneKnown,
  input  wire [32:0]   io_laneBound_0,
  input  wire [32:0]   io_laneBound_1,
  input  wire [32:0]   io_laneBound_2,
  input  wire [32:0]   io_laneBound_3,
  input  wire [32:0]   io_laneBound_4,
  input  wire [32:0]   io_laneBound_5,
  input  wire [32:0]   io_laneBound_6,
  input  wire [32:0]   io_laneBound_7,
  output reg  [7:0]    io_thresholdKnown,
  output reg  [32:0]   io_threshold_0,
  output reg  [32:0]   io_threshold_1,
  output reg  [32:0]   io_threshold_2,
  output reg  [32:0]   io_threshold_3,
  output reg  [32:0]   io_threshold_4,
  output reg  [32:0]   io_threshold_5,
  output reg  [32:0]   io_threshold_6,
  output reg  [32:0]   io_threshold_7,
  output reg           io_legalBeta
);

  wire                when_GroupThreshold_l34;
  wire                when_GroupThreshold_l34_1;
  wire                _zz_io_thresholdKnown;
  wire       [32:0]   _zz_io_threshold_0;
  wire                _zz_io_thresholdKnown_1;
  wire       [32:0]   _zz_io_threshold_2;
  wire                _zz_io_thresholdKnown_2;
  wire       [32:0]   _zz_io_threshold_4;
  wire                _zz_io_thresholdKnown_3;
  wire       [32:0]   _zz_io_threshold_6;
  wire                when_GroupThreshold_l34_2;
  wire                _zz_io_thresholdKnown_4;
  wire       [32:0]   _zz_io_threshold_0_1;
  wire       [32:0]   _zz_io_threshold_0_2;
  wire       [32:0]   _zz_io_threshold_0_3;
  wire                _zz_io_thresholdKnown_5;
  wire       [32:0]   _zz_io_threshold_4_1;
  wire       [32:0]   _zz_io_threshold_4_2;
  wire       [32:0]   _zz_io_threshold_4_3;
  wire                when_GroupThreshold_l34_3;
  wire                _zz_io_thresholdKnown_6;
  wire       [32:0]   _zz_io_threshold_0_4;
  wire       [32:0]   _zz_io_threshold_0_5;
  wire       [32:0]   _zz_io_threshold_0_6;
  wire       [32:0]   _zz_io_threshold_0_7;
  wire       [32:0]   _zz_io_threshold_0_8;
  wire       [32:0]   _zz_io_threshold_0_9;
  wire       [32:0]   _zz_io_threshold_0_10;

  always @(*) begin
    io_thresholdKnown = 8'h0;
    if(when_GroupThreshold_l34) begin
      io_thresholdKnown[0] = io_laneKnown[0];
      io_thresholdKnown[1] = io_laneKnown[1];
      io_thresholdKnown[2] = io_laneKnown[2];
      io_thresholdKnown[3] = io_laneKnown[3];
      io_thresholdKnown[4] = io_laneKnown[4];
      io_thresholdKnown[5] = io_laneKnown[5];
      io_thresholdKnown[6] = io_laneKnown[6];
      io_thresholdKnown[7] = io_laneKnown[7];
    end
    if(when_GroupThreshold_l34_1) begin
      io_thresholdKnown[0] = _zz_io_thresholdKnown;
      io_thresholdKnown[1] = _zz_io_thresholdKnown;
      io_thresholdKnown[2] = _zz_io_thresholdKnown_1;
      io_thresholdKnown[3] = _zz_io_thresholdKnown_1;
      io_thresholdKnown[4] = _zz_io_thresholdKnown_2;
      io_thresholdKnown[5] = _zz_io_thresholdKnown_2;
      io_thresholdKnown[6] = _zz_io_thresholdKnown_3;
      io_thresholdKnown[7] = _zz_io_thresholdKnown_3;
    end
    if(when_GroupThreshold_l34_2) begin
      io_thresholdKnown[0] = _zz_io_thresholdKnown_4;
      io_thresholdKnown[1] = _zz_io_thresholdKnown_4;
      io_thresholdKnown[2] = _zz_io_thresholdKnown_4;
      io_thresholdKnown[3] = _zz_io_thresholdKnown_4;
      io_thresholdKnown[4] = _zz_io_thresholdKnown_5;
      io_thresholdKnown[5] = _zz_io_thresholdKnown_5;
      io_thresholdKnown[6] = _zz_io_thresholdKnown_5;
      io_thresholdKnown[7] = _zz_io_thresholdKnown_5;
    end
    if(when_GroupThreshold_l34_3) begin
      io_thresholdKnown[0] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[1] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[2] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[3] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[4] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[5] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[6] = _zz_io_thresholdKnown_6;
      io_thresholdKnown[7] = _zz_io_thresholdKnown_6;
    end
  end

  always @(*) begin
    io_legalBeta = 1'b0;
    if(when_GroupThreshold_l34) begin
      io_legalBeta = 1'b1;
    end
    if(when_GroupThreshold_l34_1) begin
      io_legalBeta = 1'b1;
    end
    if(when_GroupThreshold_l34_2) begin
      io_legalBeta = 1'b1;
    end
    if(when_GroupThreshold_l34_3) begin
      io_legalBeta = 1'b1;
    end
  end

  always @(*) begin
    io_threshold_0 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_0 = io_laneBound_0;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_0 = _zz_io_threshold_0;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_0 = _zz_io_threshold_0_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_0 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_1 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_1 = io_laneBound_1;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_1 = _zz_io_threshold_0;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_1 = _zz_io_threshold_0_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_1 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_2 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_2 = io_laneBound_2;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_2 = _zz_io_threshold_2;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_2 = _zz_io_threshold_0_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_2 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_3 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_3 = io_laneBound_3;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_3 = _zz_io_threshold_2;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_3 = _zz_io_threshold_0_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_3 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_4 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_4 = io_laneBound_4;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_4 = _zz_io_threshold_4;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_4 = _zz_io_threshold_4_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_4 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_5 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_5 = io_laneBound_5;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_5 = _zz_io_threshold_4;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_5 = _zz_io_threshold_4_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_5 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_6 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_6 = io_laneBound_6;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_6 = _zz_io_threshold_6;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_6 = _zz_io_threshold_4_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_6 = _zz_io_threshold_0_10;
    end
  end

  always @(*) begin
    io_threshold_7 = 33'h0;
    if(when_GroupThreshold_l34) begin
      io_threshold_7 = io_laneBound_7;
    end
    if(when_GroupThreshold_l34_1) begin
      io_threshold_7 = _zz_io_threshold_6;
    end
    if(when_GroupThreshold_l34_2) begin
      io_threshold_7 = _zz_io_threshold_4_3;
    end
    if(when_GroupThreshold_l34_3) begin
      io_threshold_7 = _zz_io_threshold_0_10;
    end
  end

  assign when_GroupThreshold_l34 = (io_beta == 4'b0001);
  assign when_GroupThreshold_l34_1 = (io_beta == 4'b0010);
  assign _zz_io_thresholdKnown = (io_laneKnown[0] && io_laneKnown[1]);
  assign _zz_io_threshold_0 = ((io_laneBound_0 < io_laneBound_1) ? io_laneBound_0 : io_laneBound_1);
  assign _zz_io_thresholdKnown_1 = (io_laneKnown[2] && io_laneKnown[3]);
  assign _zz_io_threshold_2 = ((io_laneBound_2 < io_laneBound_3) ? io_laneBound_2 : io_laneBound_3);
  assign _zz_io_thresholdKnown_2 = (io_laneKnown[4] && io_laneKnown[5]);
  assign _zz_io_threshold_4 = ((io_laneBound_4 < io_laneBound_5) ? io_laneBound_4 : io_laneBound_5);
  assign _zz_io_thresholdKnown_3 = (io_laneKnown[6] && io_laneKnown[7]);
  assign _zz_io_threshold_6 = ((io_laneBound_6 < io_laneBound_7) ? io_laneBound_6 : io_laneBound_7);
  assign when_GroupThreshold_l34_2 = (io_beta == 4'b0100);
  assign _zz_io_thresholdKnown_4 = (((io_laneKnown[0] && io_laneKnown[1]) && io_laneKnown[2]) && io_laneKnown[3]);
  assign _zz_io_threshold_0_1 = ((io_laneBound_0 < io_laneBound_1) ? io_laneBound_0 : io_laneBound_1);
  assign _zz_io_threshold_0_2 = ((_zz_io_threshold_0_1 < io_laneBound_2) ? _zz_io_threshold_0_1 : io_laneBound_2);
  assign _zz_io_threshold_0_3 = ((_zz_io_threshold_0_2 < io_laneBound_3) ? _zz_io_threshold_0_2 : io_laneBound_3);
  assign _zz_io_thresholdKnown_5 = (((io_laneKnown[4] && io_laneKnown[5]) && io_laneKnown[6]) && io_laneKnown[7]);
  assign _zz_io_threshold_4_1 = ((io_laneBound_4 < io_laneBound_5) ? io_laneBound_4 : io_laneBound_5);
  assign _zz_io_threshold_4_2 = ((_zz_io_threshold_4_1 < io_laneBound_6) ? _zz_io_threshold_4_1 : io_laneBound_6);
  assign _zz_io_threshold_4_3 = ((_zz_io_threshold_4_2 < io_laneBound_7) ? _zz_io_threshold_4_2 : io_laneBound_7);
  assign when_GroupThreshold_l34_3 = (io_beta == 4'b1000);
  assign _zz_io_thresholdKnown_6 = (((((((io_laneKnown[0] && io_laneKnown[1]) && io_laneKnown[2]) && io_laneKnown[3]) && io_laneKnown[4]) && io_laneKnown[5]) && io_laneKnown[6]) && io_laneKnown[7]);
  assign _zz_io_threshold_0_4 = ((io_laneBound_0 < io_laneBound_1) ? io_laneBound_0 : io_laneBound_1);
  assign _zz_io_threshold_0_5 = ((_zz_io_threshold_0_4 < io_laneBound_2) ? _zz_io_threshold_0_4 : io_laneBound_2);
  assign _zz_io_threshold_0_6 = ((_zz_io_threshold_0_5 < io_laneBound_3) ? _zz_io_threshold_0_5 : io_laneBound_3);
  assign _zz_io_threshold_0_7 = ((_zz_io_threshold_0_6 < io_laneBound_4) ? _zz_io_threshold_0_6 : io_laneBound_4);
  assign _zz_io_threshold_0_8 = ((_zz_io_threshold_0_7 < io_laneBound_5) ? _zz_io_threshold_0_7 : io_laneBound_5);
  assign _zz_io_threshold_0_9 = ((_zz_io_threshold_0_8 < io_laneBound_6) ? _zz_io_threshold_0_8 : io_laneBound_6);
  assign _zz_io_threshold_0_10 = ((_zz_io_threshold_0_9 < io_laneBound_7) ? _zz_io_threshold_0_9 : io_laneBound_7);

endmodule
