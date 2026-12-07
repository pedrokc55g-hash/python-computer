package com.pythoncomputer.lang;

public enum OpCode {
    PUSH_CONST,      // operand = const index
    POP,
    DUP,

    LOAD_NAME,       // operand = name const index
    STORE_NAME,      // operand = name const index
    DELETE_NAME,     // operand = name const index
    DECLARE_GLOBAL,  // operand = name const index

    GET_ATTR,        // operand = attr name const index
    SET_ATTR,        // operand = attr name const index
    GET_INDEX,
    SET_INDEX,
    DELETE_INDEX,
    BUILD_SLICE,

    ADD, SUB, MUL, DIV, FLOOR_DIV, MOD, POW,
    NEG, POS, NOT,

    CMP_EQ, CMP_NEQ, CMP_LT, CMP_LTE, CMP_GT, CMP_GTE,
    CMP_IN, CMP_NOT_IN, CMP_IS, CMP_IS_NOT,

    JUMP,            // operand = target ip
    JUMP_IF_FALSE,   // pops top, jumps if falsy
    JUMP_IF_FALSE_OR_POP, // peeks top; if falsy jumps, else pops
    JUMP_IF_TRUE_OR_POP,  // peeks top; if truthy jumps, else pops

    GET_ITER,        // replaces top with PyIterator
    FOR_ITER,        // peeks iter: if hasNext pushes next, else pops iter and jumps to operand

    BUILD_LIST,      // operand = element count
    BUILD_TUPLE,     // operand = element count
    BUILD_DICT,      // operand = pair count
    LIST_APPEND,     // appends top to list at stack[size - 2 - operand]
    UNPACK_SEQ,      // operand = target count (pushes items in reverse so first pops first)
    FORMAT_VALUE,    // operand = format spec const index (-1 if none)
    JOIN_STRINGS,    // operand = count

    MAKE_FUNCTION,   // operand = const index of FunctionTemplate; pops N default values
    MAKE_CLASS,      // operand = const index of ClassTemplate
    CALL,            // operand = (posCount << 16) | kwCount; stack: callee, pos..., kwName, kwVal...
    RETURN,

    IMPORT_MODULE,   // operand = const index of module name
    IMPORT_FROM,     // peeks module, loads attr name (operand = const index), pushes attr

    PUSH_HANDLER,    // operand = catch ip
    POP_HANDLER,
    LOAD_EXCEPTION,  // pushes active exception message string
    RAISE
}
