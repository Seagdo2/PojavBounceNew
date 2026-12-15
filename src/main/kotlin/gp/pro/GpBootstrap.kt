package gp.pro

/**
 * GP 功能引导：由 ModuleManager 在模块注册完成后调用，
 * 触发各个独立 EventListener（ScaffoldHook / BetterFreezeController）的事件注册。
 */
object GpBootstrap {

    @JvmStatic
    fun init() {
        ModuleScaffoldHook
        BetterFreezeController
    }

}
