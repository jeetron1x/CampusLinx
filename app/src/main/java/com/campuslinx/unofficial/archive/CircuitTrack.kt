package com.campuslinx.unofficial.archive

import kotlin.math.*

// Circuit: the Shanghai International Circuit Grand Prix loop (5.445 km, 16 turns, driven clockwise),
// extracted from the uploaded layout model and embedded as a delta-encoded centreline at 5 m spacing
// plus the measured road half width at each station. Track resamples it to a uniform 0.5 m polyline.
// Layout data: "Shanghai International Circuit" by Dave Love, CC BY 4.0.
internal object CircuitData {
    val steps=1089
    val x=decode(
        "5yAAABn+Gf4Z/hn+Gf4Z/hr+Gf4Z/hn+Gf4Z/hn+Gf4a/hn+Gf4Z/hn+Gf4Z/hn+Gv4Z/hn+Gf4Z/hn+Gf4Z/hr+Gf4Z/hn+Gf4Z/hn+Gf4a/h" +
        "n+Gf4Z/hn+Gf4Z/hn+Gf4a/hn+Gf4Z/hn+Gf4Z/hn+Gv4Z/hn+Gf4Z/hn+Gf4Z/hr+Gf4Z/hn+GP4Z/hn+Gf4Z/hn+Gf4Z/hj+Gf4Z/hn+Gf4Z" +
        "/hn+Gf4Z/hn+GP4Z/hn+Gf4Z/hn+Gf4Z/hn+GP4Z/hf+F/4P/g7+Df4N/hH+Ev4U/hv+H/4m/jj+Qf5I/kr+Z/5s/nP+fP6i/qb+0/7T/gr/Cv" +
        "8r/0D/Wf+G/4v/vP+8//b/9v8jAC8ATQBkAIwAqgDdAO8AJwEsAW8BhgGeAbUBxgHeAeEB8AHxAfQB7wHrAdkBzAGsAYABTQEQAasAewAfALf/" +
        "dv9X/0v/S/9a/1//uP8IAD0AigDGAAoBZAGIAbYB1AHfAe8B8AHhAc0BqAFgAUUBKAERAQMB5wDTALgAmAB+AGwAaABDACIAIgDa/73/n/9+/1" +
        "f/Pf8V/+b+y/69/r3+vP68/rj+uf64/rj+uP64/rj+uP64/rj+uf64/rj+uP64/rj+uP64/rn+uP64/rj+uP64/rj+uP65/rj+uP6y/rL+sv6y" +
        "/rL+sv6y/rL+sv6y/rL+sv6y/rL+sv6y/rL+sv6y/rj+uv65/t/+9f4O/zv/Pv9P/17/Xf9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/XP" +
        "9c/1z/W/9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/XP9c/1z/bv+Y/xUAcADtAH0BuQHhAfQB1AHKAbkBswGgAZwBiwGLAYsB" +
        "iwF/AX0BcwFrAWcBUAFQAVABSgEwATEBMQEkARoBGAH5APkA9gD1APUA9QD0APUA9wD8APwA/AD8APwA/QD8APwA/AD8APwA/QD8APwA/AD8AP" +
        "wA/QD8APwA/AD8APwA/QD8APwA/gABASUBJgEuATIBUQFRAXwBgAGOAZgBoAGnAaoBtQG8AdYB1wHfAeIB5wHsAe8B8QHzAfQB9AH0AfIB8AHq" +
        "AekB4wHhAdgB1gHIAcYBqwGsAaIBmQGYAXwBbQFsAVsBRwFGAT8BFwEUAfsA/ADfAMwAzQDNAMwAzQDNAMwAzQDZANoA2wDaANoA2wDaANwA9w" +
        "ATARcBPAFAAXIBcgGUAZwBsQG8AcgB2wHfAekB6gHzAfMB8gHzAe4B7AHmAdQB0gG/AcABoQGSAZIBZwFeAVEBMwEyAQAB5gDgANgA2ADYANgA" +
        "2ADYANgA2ADYANgA2ADYAN4A/AAuAXkBrwHdAekB8gHqAdwBtgGcAXEBNwE1ATUBNQE1ATUBNQE1ATYBNQE1ATEBFAH7AK4AOAAKALD/aP9K/x" +
        "D/9/73/vf+9/72/vf+9/73/vf+9/73/vf+9/73/vb+9/73/vv+/P79/v3+/P79/v3+/P79/vz+/f79/vz+/f78/v3+/f78/v3+/f78/v3+/f78" +
        "/v3+/P77/vr++/77/vr++/77/vv++v77/vv++v77/vv++/76/vv++/76/vv++/77/vr++/77/vr++/77/vv++v77/vv++/76/vv++/77/vr++/" +
        "77/vv++v77/vv+5v6t/lr+E/4R/jD+Yv6R/q7+wv7U/vX++f7B/pD+Zv5J/jD+GP4N/g7+H/5A/mD+Zf6R/pz+xP7R/tv++f4R/z3/SP+M/4z/" +
        "jf/S/9X/1P8HAB0AQwBoAHsAkwDPANoA+wAJARQBTAFNAXsBegGRAbsBuwHDAdoB2QHZAesB7QHuAfEB9AH0AfMB8gHzAe4B5gHnAecB2gHbAd" +
        "oBuwGtAa0BngGZAZoBhQFrAWsBVgFAAT8BKgEqASkBHAEVARQBFAEUARQBFAEVARQBFAEUARQBFAEVARQBFAEUARQBFAEVARQBFAEUARQBFAEV" +
        "ARQBFAEUARQBFAEVARQBFAEUARQBFAEVARQBFAEUARQBFAEUARUBFAEUARQBFAEUARUBFAEUARQBFAEUARQBFAEVARQBFAEUARQBFAEUARUBFA" +
        "EUARQBFAEUARQBFQEUARQBFAEUARQBFQEUARQBFAEUARQBFQEUARQBFAEUARQBFQEVARUBFQEVARUBFQEVARUBFQEVARUBFgEVARUBFQEVARUB" +
        "FQEVARUBFQEVARUBFQEVARUBFQEVARYBFQEVARUBFQEVARUBFQEVARUBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUAR" +
        "QBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARQBFAEUARYBFQEVARUBFQEVARYBFQEVARUBFQEVARYBFQEV" +
        "ARUBFQEVARUBFgEVARUBFQEVARUBFgEVARUBFQEVARUBFQEWARUBFQEVARUBFQEWARUBFQEVARUBFQEWARUBFQEVARUBFQEVARYBFQEVARUBFQ" +
        "EVARYBFQENAQYBBgHUAKUA3/+9/kH+Ev4m/jr+Uf5S/lH+Uv5R/lL+Uf5S/lH+Uv5Y/mP+m/6l/r7+vv7Y/tz+2/7b/tv+2/7b/tv+2/7b/tv+" +
        "3P7b/tv+2/7b/tv+2/7b/tv+3P7b/tv+2/7b/tv+2/7b/tv+3P7b/tv+2/7b/tv+2/7b/tv+3P7b/tv+2/7b/tv+2/7Z/tj+2f7Y/tj+2f7Y/q" +
        "n+hv4p/g/+FP4Y/hv+G/4b/hv+G/4b/hr+G/4b/hv+G/4b/hr+G/4b/hv+G/4b/hv+Gv4b/hv+G/4b/hv+Gv4b/hv+G/4b/hv+Gf4Z/hn+Gf4Z" +
        "/hn+Gf4Z/hn+Gf4Z/hn+Gf4Z/hn+Gf4Z/hn+Gf4Z/hr+Gf4="
    ,100f)
    val z=decode(
        "C4EAAHIAcgByAHIAcQByAHIAcgByAHEAcgByAHIAcgBxAHIAcgByAHIAcQByAHIAcgByAHEAcgByAHIAcgBxAHIAcgByAHIAcQByAHIAcgByAH" +
        "EAcgByAHIAcgBxAHIAcgByAHIAcQByAHIAcgByAHEAcgByAHIAcgBxAHIAcgByAHIAcQByAHAAcQBxAHEAcABxAHEAcQBwAHEAcQBxAHEAcQBw" +
        "AHEAcQBxAHEAcABxAHEAcQBxAHEAcABxAHEAcQBxAGcAZgA2ACwACwDp/7j/sv+m/4j/eP9j/zT/If8S/w//4f7a/tD+xf6b/pf+cf5x/k3+TP" +
        "49/jL+Kv4c/hr+EP4R/gz+DP4O/g7+E/4W/iH+Kv5B/kn+bP5x/q3+yP7o/hH/L/9u/3n/vf/e/wAAPABfAJoAwwABAT0BcgGhAdYB5AHzAe4B" +
        "4QHWAdIB0gHYAdkB7QHyAe4B4QHFAagBXwEvAfEArgCLADYA2f98/0H/+f6i/oT+bv5d/lX+Rf47/i/+Jf4c/hj+F/4S/g3+Df4O/hH+Fv4e/i" +
        "r+NP5I/mP+eP6C/oP+gv6E/ob+h/6G/of+hv6H/ob+h/6G/of+hv6H/ob+h/6G/of+hv6H/ob+h/6H/ob+h/6G/of+hv6H/ob+h/6L/oz+jP6M" +
        "/oz+jP6M/oz+jP6M/oz+i/6M/oz+jP6M/oz+jP6M/ob+hv6F/mj+W/5K/jT+NP4s/if+KP4n/ij+KP4n/ij+KP4n/ij+KP4n/ij+KP4n/ij+KP" +
        "4n/ij+KP4n/ij+KP4n/ij+KP4n/ij+KP4n/ij+KP4o/if+KP4o/if+KP4o/if+I/4X/gz+Jv5I/rz+I/+Y/wcAogDHAO0A9gAVARoBMwEyATMB" +
        "MwFCAUMBTwFYAVwBcgFyAXMBdwGMAY0BjAGWAZ0BngGyAbEBtAGzAbQBtAG0AbQBswGwAbABrwGwAbABsAGvAbABsAGwAa8BsAGwAbABrwGwAb" +
        "ABsAGwAa8BsAGwAbABrwGwAbABrgGtAZUBlQGOAYwBcQFyAUMBQQEuASABFgELAQUB8wDlAKoApwCPAIMAdABVAEoALwAkAAwABwD9/9//xf+d" +
        "/5b/gP95/1n/WP8z/y3//f79/u/+4P7f/r3+qv6q/pj+hv6F/oD+Yf5f/lD+T/5C/jf+OP44/jj+OP43/jj+OP4+/j7+Pv4+/j7+Pv4//j/+Tv" +
        "5f/mH+ff6A/q/+sP7b/uX+B/8a/zb/Z/9w/5b/o//c/93/IQAkAEgAWABwALAAtQDfAN8AEAEpASkBXAFlAXABiwGLAawBuwHAAcMBwwHCAcMB" +
        "wwHDAcMBwwHDAcMBwwHDAcABrQGOAUoB9wCKAGYA+v+x/2j/D//n/q7+ef53/nf+d/53/nf+d/53/nf+d/52/nT+YP5Q/iz+D/4N/hT+I/4v/k" +
        "v+WP5Y/lj+WP5Y/ln+WP5Y/lj+WP5Y/lj+WP5Y/lj+WP5Y/lb+Vf5U/lX+VP5V/lT+Vf5U/lX+VP5V/lT+Vf5V/lT+Vf5U/lX+VP5V/lT+Vf5U" +
        "/lX+Vf5V/lb+Vv5W/lX+Vv5W/lX+Vv5W/lX+Vv5W/lb+Vf5W/lb+Vf5W/lb+Vf5W/lb+Vv5V/lb+Vv5V/lb+Vv5V/lb+Vv5V/lb+Vv5W/lX+Vv" +
        "5W/lX+Vv5W/lX+Zv6Q/vb+tv8+AK8AEgFUAW8BggGQAaYBqAGBAVABHAHsALgAaAAMAM7/ff8u/+r+5f6s/qP+fP5y/mv+WP5J/jT+MP4Z/hr+" +
        "Gf4P/g3+Dv4N/g3+Ef4X/hz+Iv45/j7+Uf5Y/mD+if6N/rn+uP7b/hn/GP8r/1//Xv9f/6T/sP+v/9j/8v/x/xMAJwAmAEQAcgByAHMAngCeAJ" +
        "0A5AAAAQEBGQEeAR4BOQFYAVgBawGAAYEBkQGSAZIBmwGhAaEBoQGgAaEBoQGhAaEBoQGgAaEBoQGhAaEBoAGhAaEBoQGhAaEBoAGhAaEBoQGh" +
        "AaABoQGhAaEBoQGgAaEBoQGhAaEBoQGgAaEBoQGhAaEBoAGhAaEBoQGhAaEBoAGhAaEBoQGhAaABoQGhAaEBoQGhAaABoQGhAaEBoQGhAaABoQ" +
        "GhAaEBoQGhAaABoQGhAaEBoQGhAaABoQGhAaEBoQGgAaEBoQGhAaEBoQGgAaEBoQGgAaABoAGhAaABoAGgAaABoQGgAaABoAGhAaABoAGgAaAB" +
        "oQGgAaABoAGhAaABoAGgAaABoQGgAaABoAGhAaABoAGgAaABoQGgAaABoQGhAaEBoQGhAaEBoQGhAaABoQGhAaEBoQGhAaEBoQGhAaEBoQGhAa" +
        "ABoQGhAaEBoQGhAaEBoQGhAaEBoQGhAaABoQGhAaEBoQGhAaEBoQGhAaEBoQGhAaABoQGhAaABoAGhAaABoAGgAaABoAGgAaEBoAGgAaABoAGg" +
        "AaEBoAGgAaABoAGgAaABoQGgAaABoAGgAaABoQGgAaABoAGgAaABoQGgAaABoAGgAaABoAGhAaABoAGgAaABoAGhAaABoAGgAaABoAGgAaEBoA" +
        "GgAaABoAGmAakBqgHDAdgB6QF1AbEAyf9m/zT/Af8C/wH/Av8C/wH/Av8C/wH/Av/3/uf+o/6Y/oL+gf5t/mv+a/5r/mr+a/5r/mv+av5r/mv+" +
        "a/5r/mr+a/5r/mv+av5r/mv+a/5q/mv+a/5r/mr+a/5r/mv+a/5q/mv+a/5r/mr+a/5r/mv+av5r/mv+a/5q/mv+a/5t/mz+bf5t/m3+bP5t/p" +
        "T+u/5w/xYAWQBwAHkAeQB4AHkAeQB5AHkAeQB5AHkAeQB5AHkAeQB5AHkAeQB4AHkAeQB5AHkAeQB5AHkAeQB5AHkAeQB5AHkAdABxAHEAcQBx" +
        "AHEAcQBxAHIAcQBxAHEAcQBxAHEAcQByAHIAcgByAHIAcgA="
    ,100f)
    val half=decode(
        "1AMAAOX//f/t/+P/7v/0/wMAIgAdAA4ACQDm/9//7//4/wMAIAAaAAsADQDp/+v/CQANACMABQAAAAAAAADl/9f/+P8GACAAJgAAAAAAAADr/+" +
        "//BgAQABAAAAAAAAAAAADZ//f/DQAWAA0AAAAAAAAA3f/U/wQADwAYABoA7v/L/9n/3//0/yEAHQARACcACgAaAAsAAAAAAAAAAAAAAOz/zP/N" +
        "/83/1//W/9//7P/1/wQABwAIAAIA+v/7//j/+/8AAP//AAAAAPv//f/7//7//v/7/wEA/P8AAAAAAAAAAAAAAAADAAUAAwAAAP7//f8AAP//AA" +
        "D8////AAAAAAAAAwAAAP///v8AAAMABAAEAAcA/f8AAP//+/8CAAAA//8EAP7//f////v/AAACAAEAAwACAAIABQAGAAQAAwD+//z//f8AAAAA" +
        "AgD///v//P/5//3/AAACAAMAAgACAAAAAAAAAPv/+//9/wAAAAAAAAMABQADAAQAAAAAAP7/AAABAAEABAAFAAYADAAVACUAPwBYAEAAGADf/5" +
        "z/q//B/+D/BAD9//v/+//6/wMAAwABAAAA/P/6//7/AgABAAQAAAAAAAAA//8AAP//AAABAAAAAAAAAAYACwASABYAFgAXABYAFAAWABcAHAAh" +
        "ACIAKwALAAAAAAAAAAAAAAAAAIz/kf+w/9b/AAADAAMAAAD9//z/AAAAAAQAAgACAPz/AAAAAAIACQADAAUA///5////+////wMA/f8CAAUAAA" +
        "AHAAAA+//9//f/+/8AAAAAAAAIAAYACAAAAPr//P/4//z/AAAAAAAAAAAAAAAAAAAAAAEAAwAEAAAA/v8CAAMABAAEAAIA/v/+//v//P8xAE8A" +
        "XQBhAPn/v/+q/6L/1P/u//f//f8AAAAAAAAEAAQAAQADAP//AAAEAP//AAD9//j//f8AAAAABAADAP3//v8BAAEABAABAPz//f///wEAAwACAP" +
        "3///8BAAEAAgAAAPz//f8AAAAAAAAEAAQABwADAAAA/f/6//v/AAAAAAQAAQABAAEA/f8BAAEAAwD+/wAA/v/7/wMA//8BAAEA/f////3///8A" +
        "AAEAAwAEAAAAAQABAAEAAQAAACoATQBpAHIAAAAAAAAAvP+u/77/zv/b/+r/9v/3//z/AQABAAUABgADAP3//P/3//7/AAAAAAUACAABAPz/+/" +
        "/7/wAAAAAAAAQAAwAEAP7/AAAAAAEACAAEAAoACAAAAAYA/v/9/////P/+/wEABAD+//v/+P/y//f///8AAAAAAQACAP3/AAAAAAAAAAAAAAAA" +
        "AAAAAAAAAAAAAAcA/f/8/wAAAAACAA4AJgBLAEQAMgAHALv/u//E/9P/+//9/wAAAwADAAEAAQAEAAYABQADACYAPwBKAEsA/P/F/7L/sP/Z//" +
        "X/AAAFAAQABQD+//3//P/8/wAA//8BAAEAAAAEAAIABgAGAP//AQD6//n//v/9/wEAAgAFAAQAAwAIAAAAAgD///f//P/3//z//v8BAAUAAwAD" +
        "AP//+//+//3/AQACAAEAAQAAAAEAAQAAAP7//v/+//z//v///wEABQAEAAUAAgD///7//P8AAAAAAAACAP7//f/9//3///8BAAIAAgACAAIAAA" +
        "D+/////v///wcACQAKAAoAAAD5//j/9f/7/wAAAQACAP7//f/9/wEAAgABAAIA+v8CAAAA/v8DAPv//v8AAAAAAAAAAAIACAAAAPr//P8AAAAA" +
        "AAAAAAAAAAAAAAAAAAADAA8ACwAIAAcABgAFAAgABQAAAP3//P/7//7/BAABAAIAAwD+/wMAAgD//////v//////AAAAAP7/AgD+//3/AAD//w" +
        "MAAAADAAEAAAAGAP3/+v/2/+//9f/3//7/AgAAAP/////+//3///////7/AwAEAAMAAgD+//7/AQAAAP7//v/8//7/AgADAAIAAQD//wEAAwAE" +
        "AAIA/v/8//z/+v///wAAAAAAAAMABQADAAAA/v///wMAAAD+//z/+/8AAAAABQAEAP///v/9//3/AAAAAAAAAAAAAAAAAAAAAAQABwAEAP3//P" +
        "/8/wAAAwABAAAA///+/wMAAgABAP3//P/8/wAAAAAAAAMAAwACAAEAAAD+//3//f///wAAAAADAAEA/f///wAAAAAFAAYABwAAAP3//P/8//3/" +
        "AQABAAAAAgABAAEAAgAAAPz//v/9//3/AAAAAC0AMQAyADEA1f/U/83/0f/9//v/AgD/////AwABAAAAAAD+////AwAEAAQAAQD+//7/AAABAP" +
        "7////9////AgADAAEAAAABAAAAAQAAAPv//f/9/wAAAAABAAMABAADAAQAAgD+//3//P8AAAAA/f////7/AAAFAAQAAgAAAP7//f//////////" +
        "/wMAAgABAP///P/+/wEABAADAP3//P/8/wAAAAAAAAQABAAEAAMAAQD+//z//P8BAAEAAgABAAAAAQABAAAA/v/6//v/AAAAAAAAAAAAAAAAAA" +
        "AAAAAAAwAHAA4AGgAtADEAKgAbAPj/9v///woAGgAXAAoA/P/s/+L/2//Y/9z/3//o//H//f8BAAMABwAAAAAA///7//7///8AAAAA/P/5//3/" +
        "//8FAAkAAwAAAPn/9v/7/wAABQAKAAQAAgABAAAAAgAAAPr/9v/1/wAAAAAAAAAADQAKAAcAAwD///3/+f/1//X/AAAAAAAAAAADAA8AFgA0AG" +
        "sAZQAyAAAAw/+V/5z/vv/8////BgACAP///f/5/wAABwAHAAMAAAD9////AwADAD8AbgCFABEAAAAAAAAAzv+v/9H/1//f/+f/6f/z//n//P8A" +
        "AAAAAwADAAQAAwD9//7/DAAvAFkAeAAwAAAAAAAAAAAAAAA="
    ,100f)
    // base64 of little-endian [int32 first value][int16 deltas...] in centimetres (scale 100)
    private fun decode(s:String,scale:Float):FloatArray {
        val bytes=java.util.Base64.getDecoder().decode(s)
        val bb=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val out=FloatArray(1+(bytes.size-4)/2)
        var acc=bb.int/scale
        out[0]=acc
        for(i in 1 until out.size) { acc+=bb.short/scale;out[i]=acc }
        return out
    }
}
