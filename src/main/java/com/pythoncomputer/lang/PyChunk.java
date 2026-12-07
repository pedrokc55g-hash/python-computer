package com.pythoncomputer.lang;

import java.util.ArrayList;
import java.util.List;

public final class PyChunk {
    public record Instruction(OpCode op, int operand, int line) {}
    public record FunctionTemplate(String name, List<String> params, int defaultCount, PyChunk chunk) {}
    public record ClassTemplate(String name, PyChunk bodyChunk) {}

    public final String name;
    public final List<Instruction> code = new ArrayList<>();
    public final List<Object> constants = new ArrayList<>();

    public PyChunk(String name) {
        this.name = name;
    }

    public int addConst(Object value) {
        for (int i = 0; i < constants.size(); i++) {
            Object existing = constants.get(i);
            if (existing == null && value == null) return i;
            if (existing != null && existing.equals(value) && existing.getClass() == value.getClass()) {
                return i;
            }
        }
        constants.add(value);
        return constants.size() - 1;
    }

    public int emit(OpCode op, int operand, int line) {
        code.add(new Instruction(op, operand, line));
        return code.size() - 1;
    }

    public int emit(OpCode op, int line) {
        return emit(op, 0, line);
    }

    public void patchJump(int instructionIndex, int targetIp) {
        Instruction old = code.get(instructionIndex);
        code.set(instructionIndex, new Instruction(old.op(), targetIp, old.line()));
    }

    public int currentIp() {
        return code.size();
    }
}
