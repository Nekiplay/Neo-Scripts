-- Run as a Neo-Scripts client script. The first run downloads PyTorch.
-- Expected console output includes cpu() or gpu(0).
local djl = require("djl")
local id = "device_check"
djl.create_model(id, {input_size = 2, layers = {4}, output_size = 1, mode = "regression"})
print("DJL device = " .. djl.get_model_info(id).device)
djl.train(id, {epochs = 1, batch_size = 2}, {
    inputs = {{0, 1}, {1, 0}},
    labels = {1, 1}
})
print("Prediction after one epoch = " .. djl.predict(id, {0, 1})[1])
djl.close(id)
