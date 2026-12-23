package vn.pushcluster.diag

import java.lang.reflect.Modifier

/** Liệt kê hàm và hằng số của thư viện có sẵn trên xe, viết gọn để vừa một ảnh chụp. */
internal object ApiDump {
    /** Lớp của từng đối tượng, các giao diện nó cài đặt và những kiểu khai báo bên trong đó. */
    fun types(objects: List<Any>): List<Class<*>> {
        val found = LinkedHashSet<Class<*>>()
        fun add(type: Class<*>?) {
            if (type == null || type == Any::class.java || !found.add(type)) return
            add(type.superclass)
            type.interfaces.forEach(::add)
            safely { type.declaredClasses }.forEach { if (it.isInterface) add(it) }
        }
        objects.forEach { add(it.javaClass) }
        return found.toList()
    }

    /** Những giao diện khác lấy được từ [types], ví dụ phần điều khiển trang của cụm đồng hồ. */
    fun related(types: List<Class<*>>): List<Class<*>> = types.flatMap { publicMethods(it) }
        .filter { it.parameterCount == 0 && it.returnType.isInterface && it.returnType.name.startsWith("com.ecarx.") }
        .map { it.returnType }.distinct() - types.toSet()

    fun describe(type: Class<*>): String {
        val methods = publicMethods(type).map { m ->
            val result = if (m.returnType == Void.TYPE) "" else ":${m.returnType.simpleName}"
            "${m.name}(${m.parameterTypes.joinToString(",") { it.simpleName }})$result"
        }
        return "${type.name} { ${methods.distinct().sorted().joinToString(" ")} }"
    }

    fun constants(type: Class<*>): String? {
        val values = safely { type.declaredFields }
            .filter { Modifier.isStatic(it.modifiers) && Modifier.isFinal(it.modifiers) && (it.type == Integer.TYPE || it.type == String::class.java) }
            .mapNotNull { f -> runCatching { f.isAccessible = true; "${f.name}=${f.get(null)}" }.getOrNull() }
        return if (values.isEmpty()) null else "${type.name}: ${values.joinToString(" ")}"
    }

    private fun publicMethods(type: Class<*>) = safely { type.declaredMethods }.filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }

    /** Lớp trong firmware có thể tham chiếu tới lớp không tồn tại; khi đó bỏ qua phần không đọc được. */
    private fun <T> safely(read: () -> Array<T>): List<T> = try { read().toList() } catch (_: LinkageError) { emptyList() }
}
