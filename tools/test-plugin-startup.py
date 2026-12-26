"""Exercise the real renderer startup hook with host lifecycle/Xposed stubs.

Checks cold start, publication order, wrong package, repeated lifecycle calls,
late loading, and fail-closed discovery. Does not execute Android rendering.
"""
from pathlib import Path
import subprocess, json, sys

project = Path(__file__).resolve().parents[1]
out = Path(sys.argv[1]) if len(sys.argv) > 1 else project / 'build/host-plugin-startup'
java = Path('C:/Program Files/Java/jdk-21.0.9+10/bin')
sources = {
'android/content/Context.java': '''package android.content;
import android.app.KeyguardManager;
import android.os.*;
public class Context {
 public static BroadcastReceiver receiver;
 public static boolean unlocked,locked;
 public <T> T getSystemService(Class<T> type) {
  if(type==UserManager.class)return type.cast(new UserManager());
  return type.cast(new KeyguardManager());
 }
 public void registerReceiver(BroadcastReceiver r,IntentFilter f,String permission,Handler h,int flags) {
  if(receiver!=null)throw new AssertionError("duplicate receiver");receiver=r;
 }
 public void unregisterReceiver(BroadcastReceiver r) {
  if(receiver!=r)throw new AssertionError("wrong receiver");receiver=null;
 }
 public static final int RECEIVER_EXPORTED=2;
}''',
'android/content/Intent.java': '''package android.content;
public class Intent {public static final String ACTION_USER_UNLOCKED="unlock", ACTION_USER_PRESENT="present", ACTION_SCREEN_ON="screen"; }''',
'android/content/IntentFilter.java': '''package android.content;
public class IntentFilter {public IntentFilter(String action){} public void addAction(String action){} }''',
'android/content/BroadcastReceiver.java': '''package android.content;
public abstract class BroadcastReceiver {public abstract void onReceive(Context context,Intent intent);}''',
'android/app/KeyguardManager.java': '''package android.app;
public class KeyguardManager {public boolean isKeyguardLocked(){return android.content.Context.locked;}}''',
'android/os/UserManager.java': '''package android.os;
public class UserManager {public boolean isUserUnlocked(){return android.content.Context.unlocked;}}''',
'android/os/Process.java': '''package android.os;
public class Process {public static final int THREAD_PRIORITY_BACKGROUND=10;}''',
'android/os/HandlerThread.java': '''package android.os;
public class HandlerThread {public HandlerThread(String name,int priority){} public void start(){} public Object getLooper(){return this;}
 public void quitSafely(){} }''',
'android/os/Handler.java': '''package android.os;
import java.util.ArrayDeque;
public class Handler {
 public static final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
 public Handler(Object looper){} public boolean post(Runnable r){return tasks.offer(r);}
 public boolean postDelayed(Runnable r,long delay){if(delay<=0)throw new AssertionError("missing settle interval");return post(r);}
 public boolean hasCallbacks(Runnable r){return tasks.contains(r);}
 public static void next(){tasks.remove().run();}
}''',
'android/app/Application.java': '''package android.app;
public class Application extends android.content.Context { private final String pkg;
 public Application(String pkg){this.pkg=pkg;} public String getPackageName(){return pkg;}}
''',
'android/app/AndroidAppHelper.java': '''package android.app;
public class AndroidAppHelper {public static Application app;
 public static Application currentApplication(){return app;}}
''',
'android/app/Instrumentation.java': 'package android.app; public class Instrumentation {}',
'de/robv/android/xposed/XC_MethodHook.java': '''package de.robv.android.xposed;
public class XC_MethodHook {public static class MethodHookParam {public Object[] args;}
 protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}}
''',
'de/robv/android/xposed/XposedHelpers.java': '''package de.robv.android.xposed;
public class XposedHelpers {public static XC_MethodHook hook;public static int installs;
 public static void findAndHookMethod(Class<?> owner,String name,Object... args){
  if(!owner.getName().equals("android.app.Instrumentation")||!name.equals("callApplicationOnCreate"))throw new AssertionError("wrong lifecycle");
  installs++;hook=(XC_MethodHook)args[args.length-1];}
 public static void before(android.app.Application app)throws Throwable {
  XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam();p.args=new Object[]{app};hook.beforeHookedMethod(p);}}
''',
'com/axuan/vivoislandplus/NativeIslandAdapter.java': '''package com.axuan.vivoislandplus;
final class NativeIslandAdapter {static int calls;static boolean fail;static ClassLoader seen;
 static void installRenderer(ClassLoader loader){if(android.app.AndroidAppHelper.currentApplication()==null)throw new AssertionError("early discovery");
  calls++;seen=loader;if(fail)throw new IllegalStateException("ambiguous contract");}}
''',
'com/axuan/vivoislandplus/IslandPlus.java': '''package com.axuan.vivoislandplus;
final class IslandPlus {static String last;static void log(String text){last=text;}}
''',
'com/axuan/vivoislandplus/PluginRendererStartupTest.java': '''package com.axuan.vivoislandplus;
import android.app.*;import de.robv.android.xposed.*;
import android.content.Context;
import android.os.Handler;
public class PluginRendererStartupTest {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 public static void main(String[] args)throws Throwable {
  ClassLoader loader=PluginRendererStartupTest.class.getClassLoader();
  Application app=new Application("com.vivo.systemuiplugin");
  String mode=args[0];
  if(mode.equals("late")) {
   AndroidAppHelper.app=app;Context.unlocked=true;
  }
  PluginRendererStartup.install(loader);PluginRendererStartup.install(loader);
  if(mode.equals("late")){
   check(NativeIslandAdapter.calls==0&&XposedHelpers.installs==0,"late binding stays off calling thread");
   Handler.next();Handler.next();
  }
  else {
   check(NativeIslandAdapter.calls==0&&XposedHelpers.installs==1,"defer cold discovery exactly once");
   XposedHelpers.before(app);check(NativeIslandAdapter.calls==0,"unpublished application");
   Application other=new Application("another.package");AndroidAppHelper.app=other;
   XposedHelpers.before(other);XposedHelpers.before(app);check(NativeIslandAdapter.calls==0,"wrong application");
   AndroidAppHelper.app=app;NativeIslandAdapter.fail=mode.equals("failure");
   XposedHelpers.before(app);XposedHelpers.before(app);
   check(NativeIslandAdapter.calls==0&&Handler.tasks.size()==1,"queue one attempt outside lifecycle callback");
   Context.locked=true; Handler.next();
   check(NativeIslandAdapter.calls==0&&Handler.tasks.isEmpty(),"wait for unlock");
   Context.unlocked=true; Context.receiver.onReceive(app,null);
   check(Handler.tasks.isEmpty(),"available CE alone does not dismiss keyguard");
   Context.locked=false; Context.receiver.onReceive(app,null);Context.receiver.onReceive(app,null);
   check(Handler.tasks.size()==1,"coalesce unlock signals");
   Context.locked=true;Handler.next();
   check(NativeIslandAdapter.calls==0,"recheck lock after settle interval");
   Context.locked=false;Context.receiver.onReceive(app,null);Handler.next();
   check(IslandPlus.last.contains(mode.equals("failure")?"unavailable":"completed"),"discovery result");
  }
  check(NativeIslandAdapter.calls==1&&Context.receiver==null,"one discovery attempt; release receiver");
  check(NativeIslandAdapter.seen==loader,"original plugin loader");
  System.out.println("PASS "+mode);
 }
}
''',
}
files=[]
for name, source in sources.items():
    path=out/'src'/name
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(source,'utf8')
    files.append(path)
classes=out/'classes';classes.mkdir(parents=True,exist_ok=True)
subprocess.run([str(java/'javac.exe'),'--release','8','-encoding','UTF-8','-d',str(classes),
                str(project/'PluginRendererStartup.java'),str(project/'UnlockStartup.java'),*[str(p) for p in files]],check=True)
results=[]
for mode in ['cold','late','failure']:
    run=subprocess.run([str(java/'java.exe'),'-cp',str(classes),
                        'com.axuan.vivoislandplus.PluginRendererStartupTest',mode],check=True,capture_output=True,text=True)
    print(run.stdout.strip());results.append(run.stdout.strip())
(out/'results.json').write_text(json.dumps({'scope':'host lifecycle stubs; no Android rendering','results':results},indent=2),'utf8')
