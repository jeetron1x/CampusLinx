package com.campuslinx.unofficial.adventure

import android.graphics.Bitmap


// Left halves of the field sprites, including the centre column. One symbol = one pixel.
// # ink, + shadow, a base, b light, c highlight, w face, g gold, p cheek.
private val roster = listOf(
    """
.#......
#a#.....
#ab#..##
#ab+##ba
#b+abbba
.#+aaaab
.#aaawwa
#aww#www
#+ww#www
.#ppwww#
..#+www+
..#ggggg
.#a+wwwb
.#+a+ww+
..##+##+
...##..#
""",
    """
..#....#
.#a#..#g
.#ba##gg
..#abba#
.#aabbbb
#aaawwwa
#aaw#www
#abw#wwg
#+awwwgg
.#apwwwa
.#++aaa+
#ba+wbbw
#a+#bwwb
.###+bb+
...#gg##
....##..
""",
    """
..#..#..
.#g##g#.
..#gg#..
...#g#..
###.#a##
#ba#aaab
.#aabbbb
..#aacca
.#ab#aaa
.#aa#aww
..#ppww#
...#gggg
..#aaawb
..#+a+ww
...#+##+
...##..#
""",
    """
.....###
...##cbb
..#cbbcb
.#cbbaaa
##ba+abb
#ga#bcca
#g+gaaaa
.##g+www
..##w##w
.#b#pwww
#cbba+ww
#baabbbb
.#aabcba
..#aa++a
...#+##+
....#..#
""",
    """
..#.....
.#g#...#
.#ag#.#g
..#aa##a
#.#abbbb
#b#aaaba
#ab#a#bb
#a+#a#aw
#a+#ppww
#+a+#aa#
#++aaagg
.#a+aawg
..#+a+ww
...#a+#a
...###.#
""",
    """
.......#
......#c
#....#bc
#b###bba
#abbbbaa
.#aacaaa
.#baa#aa
..#ab#+w
...#+www
....#++g
.....##a
......#+
.......#
.......#
""",
    """
..#..###
...##gaa
.##ggbba
#cb#bbbb
#bb#aaab
#ba#a#aw
.#+#a#ww
.#b#ppw#
#cb+#www
#ba#gagg
.##+a###
..#a+ggg
...##+++
....#+##
.....#..
""",
    """
..##....
.#cb#...
.#bp#...
.#ap#...
.#ap#.##
..#a##bg
..#abba#
.#bccaaa
.#ba#aaa
.#aa#aww
..#ppww#
...#abbb
..#abgaa
..#+wwwb
..#aa##a
...##..#
""",
    """
......##
....##cb
...#cbbb
..#bbaaa
..#baa++
.#ba+###
.#a+#+++
.#a+#ww+
.#a+#ww+
..#a#+++
...#gggg
..#a+ggg
.#ba+aag
.#wa+aag
..##+aa+
...#++##
...###..
"""
)
private val tints = listOf(
    "ae4541 ec6538 ffaa45 ffe7a3", "186184 239ba7 60eace bcfff0",
    "247052 63b547 a9e854 eeff96", "57777d 83a5ac cde1da fff7e4",
    "a82f50 e54953 ff8262 ffd389", "124357 157591 39b9ca 96ffff",
    "a05629 e89629 ffcc42 fff7ad", "a44130 d95742 ff8769 ffd7bb",
    "135064 168f95 4bdfbf b6ffe4"
)

internal fun pixelSprite(id: Int, dye: Int = 1, stride:Int = 0, facingAway:Boolean=false): Bitmap {
    val rows = roster[id].trim().lines()
    val tint = if (id == 8) listOf(0,8,7)[dye] else id
    val palette = ("192526 " + tints[tint] + " fff7db ffb838 ff828f").split(" ")
        .map { it.toInt(16) or -0x1000000 }
    return Bitmap.createBitmap(15,rows.size,Bitmap.Config.ARGB_8888).apply {
        rows.forEachIndexed { y,row -> row.forEachIndexed { x,ch ->
            val i = "#+abcwgp".indexOf(ch)
            if (i >= 0) {
                val pixel=if(id==8 && facingAway && y in 5..9 && x>=4) palette[if(y==9) 1 else 2] else palette[i]
                setPixel(x,if(y>=15 && stride<0) y-1 else y,pixel)
                setPixel(14-x,if(y>=15 && stride>0) y-1 else y,pixel)
            }
        } }
    }
}
