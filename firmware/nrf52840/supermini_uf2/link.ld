ENTRY(Reset_Handler)
MEMORY { FLASH (rx) : ORIGIN = APP_BASE, LENGTH = 16K
         RAM (rwx) : ORIGIN = 0x20004000, LENGTH = 240K }
__stack_top = ORIGIN(RAM)+LENGTH(RAM);
SECTIONS {
 .vectors : { KEEP(*(.vectors)) } > FLASH
 .text : { *(.text*) *(.rodata*) } > FLASH
 .ARM.exidx : { *(.ARM.exidx*) } > FLASH
 .diag (NOLOAD) : { KEEP(*(.diag)) } > RAM
 .data : { *(.data*) } > RAM AT> FLASH
 .bss (NOLOAD) : { *(.bss*) *(COMMON) } > RAM
 /DISCARD/ : { *(.comment*) *(.note*) }
 ASSERT(SIZEOF(.data)==0, "initialized data requires startup copy")
 ASSERT(SIZEOF(.bss)==0, "bss requires startup zero")
 ASSERT(ADDR(.vectors)==APP_BASE, "wrong application address")
 ASSERT(ADDR(.diag)==0x20004000, "diagnostic address changed")
}
