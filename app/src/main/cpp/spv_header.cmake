# Wraps glslc "-mfmt=c" output ({0x...}) into a named C array.
file(READ "${IN}" _words)
file(WRITE "${OUT}" "#pragma once\n#include <cstdint>\nstatic const uint32_t ${NAME}[] = ${_words};\n")
