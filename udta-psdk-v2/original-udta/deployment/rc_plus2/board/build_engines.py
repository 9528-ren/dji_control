"""Build fixed-shape ONNX graphs on the destination Jetson with TensorRT 8.5."""

import argparse
from pathlib import Path

import tensorrt as trt


class FirstTactic(trt.IAlgorithmSelector):
    """Select a supported tactic without benchmarking the full tactic list."""
    def __init__(self):
        super().__init__()

    def select_algorithms(self, context, choices):
        if not choices:
            return []
        return [min(range(len(choices)), key=lambda i: choices[i].workspace_size)]

    def report_algorithms(self, contexts, selected):
        pass


def build(source, output):
    logger = trt.Logger(trt.Logger.WARNING)
    builder = trt.Builder(logger)
    network = builder.create_network(1 << int(trt.NetworkDefinitionCreationFlag.EXPLICIT_BATCH))
    parser = trt.OnnxParser(network, logger)
    if not parser.parse(source.read_bytes()):
        errors = "\n".join(str(parser.get_error(i)) for i in range(parser.num_errors))
        raise RuntimeError(f"Cannot parse {source.name}\n{errors}")
    if any(any(d <= 0 for d in network.get_input(i).shape) for i in range(network.num_inputs)):
        raise ValueError("Only fixed input ONNX shapes are supported")
    config = builder.create_builder_config()
    config.set_memory_pool_limit(trt.MemoryPoolType.WORKSPACE, 1 << 30)
    config.avg_timing_iterations = 1
    config.set_flag(trt.BuilderFlag.DISABLE_TIMING_CACHE)
    if builder.platform_has_fast_fp16:
        config.set_flag(trt.BuilderFlag.FP16)
    selector = FirstTactic()
    config.algorithm_selector = selector
    engine = builder.build_serialized_network(network, config)
    if engine is None:
        raise RuntimeError(f"TensorRT build failed for {source.name}")
    temporary = output.with_suffix(".engine.part")
    with temporary.open("wb") as file:
        file.write(engine)
    temporary.replace(output)
    print(f"Saved {output} ({output.stat().st_size} bytes)", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", nargs="+", type=Path)
    args = parser.parse_args()
    for source in args.models:
        target = source.with_suffix(".engine")
        if not target.is_file():
            print(f"Building {source}", flush=True)
            build(source, target)


if __name__ == "__main__":
    main()
