package hsh.ou.zz.ios;

/** 可下拉关闭的把手回调。 */
public interface DragListener {
    void begin();

    void pull(float dy);

    void release(float dy, float velocity);
}
