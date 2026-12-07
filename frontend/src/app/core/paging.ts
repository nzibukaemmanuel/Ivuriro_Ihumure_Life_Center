/** How many rows every paginated table shows per page until the person picks another size. */
export const PAGE_SIZE = 10;

/** The sizes offered in the "Rows per page" box. The server accepts up to 100. */
export const PAGE_SIZES: readonly number[] = [10, 25, 50, 100];
