package io.github.prayasj.portkraken.core.net

object Servers {
    /** [name] on [base], whatever trailing slash the base came with. */
    fun url(base: String, name: String): String = "${base.trimEnd('/')}/${name.trimStart('/')}"
}
