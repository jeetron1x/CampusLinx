package com.campuslinx.unofficial.adventure

data class Problem(val question:String,val answer:String,val choices:List<String>,val explanation:String)

fun problem(id:Int, round:Int, seed:Int):Problem {
    val n=(seed+id*5+round*7).mod(11)+3
    val m=n%4+2
    val p=when((round+id+seed.mod(8)).mod(8)) {
        0 -> Problem("What is $n in binary?",n.toString(2),listOf(n,n+1,n-1).map { it.toString(2) },
            "Read the bits from right to left as powers of two.")
        1 -> Problem("If f(x) = x² + $m, what is f′($n)?","${2*n}",listOf("${2*n}","${2*n+m}","${n*n+m}"),
            "The derivative of x² is 2x. The constant term disappears.")
        2 -> Problem("A loop runs $n times. Each pass executes $m additions. Total?","${n*m}",
            listOf("${n*m}","${n+m}","${n*m+1}"),"Multiply the number of passes by the work per pass.")
        3 -> Problem("A connected tree has $n vertices. How many edges?","${n-1}",
            listOf("${n-1}","$n","${n+1}"),"A tree with n vertices has n − 1 edges.")
        4 -> Problem("What is ${n*m+1} mod $m?","1",listOf("1","0","$m"),
            "Modulo returns the remainder. ${n*m+1} = $n × $m + 1.")
        5 -> Problem("A $m Ω resistor carries $n A. Find the voltage.","${n*m} V",
            listOf("${n*m} V","${n+m} V","${n*m+m} V"),"Ohm’s law gives V = I × R.")
        6 -> Problem("How many distinct bit patterns fit in $m bits?","${1 shl m}",
            listOf("${1 shl m}","${(1 shl m)-1}","${(1 shl m)+1}"),"Each bit doubles the number of possible patterns.")
        else -> Problem("Solve for x.  $m × x + 2 = ${m*n+2}","$n",listOf("$n","${n+1}","${n-1}"),
            "Subtract 2, then divide by $m.")
    }
    return p.copy(choices=p.choices.shuffled(kotlin.random.Random(seed+31*id+round)))
}
