#include "Scarecrow/Server.hpp"
	

function(HexPatchOn) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return hexPatch(pkg, "0x2f696dc", "RET", "0", "libil2cpp.so"); // Offset, replace asm / hex, indent, libname
}


function(HexPatchOff) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return resPatch(pkg, "0x2f696dc", "0", "libil2cpp.so");
}

function(HookMethodOn) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return hookMethod(pkg, "0x8b38b8", "0x1043040", "libil2cpp.so");
}

function(HookMethodOff) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return resPatch(pkg, "0x8b38b8", "0", "libil2cpp.so");
}

function(HookFieldOn) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return hookField(pkg, "0xC4D4B0", "10.5", "0x88", "libil2cpp.so");
}

function(HookFieldOff) {
    char* pkg = const_cast<char*>(processGame.c_str());
    return resPatch(pkg, "0xC4D4B0", "0", "libil2cpp.so");
}

    /*
    TYPE_DWORD
	TYPE_FLOAT
	TYPE_DOUBLE
	TYPE_WORD
	TYPE_BYTE
	TYPE_QWORD

	ALL
	B_BAD
	V
	C_ALLOC
	C_BSS
	CODE_APP
	C_DATA
	C_HEAP
	JAVA_HEAP
	A_ANONMYOUS
	CODE_SYSTEM
	STACK
	ASHMEM
    */
