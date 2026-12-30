package org.campusflow;

import java.util.List;
import java.util.Map;

final class TeachingExamples {
    record Unit(String title, String objective, String example) {}
    record Discussion(String question, String answer) {}
    record Course(List<Unit> units, List<Discussion> discussions, String reviewWork, String sampleAnswer,
                  String previewWork, String previewAnswer, String revision) {}

    static final Map<String, Course> BY_COURSE = Map.of(
        "高等数学", new Course(
            List.of(
                new Unit("函数复习与极限记号","复习定义域、奇偶性，区分函数值和极限。","f(x)=(x²−1)/(x−1) 在 x=1 处没有定义，但 x 趋近 1 时函数值趋近 2。"),
                new Unit("数列极限与夹逼准则","找到上下界，判断两者是否趋向同一个极限。","当 n≥1，−1/n ≤ sin(n)/n ≤ 1/n。两个界限都趋向 0，所以中间的数列也趋向 0。"),
                new Unit("函数极限与连续性","分别计算左右极限，并与该点的函数值比较。","已知 f(x)=x+1（x<1）和 f(x)=2x（x≥1），在 x=1 处左右都趋向 2，且 f(1)=2。"),
                new Unit("间断点的分类","用左右极限区分可去间断、跳跃间断和第二类间断。","把 f(1) 从 2 改为 3 时，两侧极限仍等于 2，产生的是可去间断。")),
            List.of(
                new Discussion("夹逼准则只有上界趋于 0，可以直接说原数列趋于 0 吗？","需要下界也趋于 0。只知道上界时，原数列有可能趋于负值，甚至没有极限。"),
                new Discussion("分段函数在连接点左右极限相同，是不是一定连续？",""),
                new Discussion("老师，我用 |sin(n)/n|≤1/n 写证明，需要再单独写下界吗？","绝对值不等式已包含两边界。答题时写出 −1/n≤sin(n)/n≤1/n 并说明两边同趋于 0，就很完整。")),
            "用夹逼准则证明 sin(n)/n 收敛，并给出极限。",
            "由 −1≤sin(n)≤1 得 −1/n≤sin(n)/n≤1/n，两个界限均趋于 0，因此极限为 0。",
            "判断分段函数 f(x)=x+1（x<1）、f(x)=2x（x≥1）在 x=1 处是否连续。写出左极限、右极限与函数值。",
            "左极限为 2，右极限为 2，f(1)=2，所以在 x=1 处连续。",
            "把左极限、右极限和函数值分别写出来，再得出连续性结论。"),
        "大学英语", new Course(
            List.of(
                new Unit("校园交流与礼貌用语","用礼貌表达向他人询问，掌握问路和求助句型。","Could you tell me where the library is?"),
                new Unit("阅读主旨与段落结构","定位主题句，区分支持性细节与段落的中心观点。","The campus garden improves student wellbeing. 两段例子或者调查数据应解释这句话。"),
                new Unit("转述资料与引用","保留原意，用自己的措辞表达，并标注来源。","原文：The survey included 120 students. 转述：A total of 120 students took part in the survey."),
                new Unit("一分钟课堂陈述","按观点、例子与结论组织简短陈述。","先给结论，再选一个相关事实或故事支持，最后用一句话收束。")),
            List.of(
                new Discussion("主题句是不是总在段落第一句？","不一定。先找多处细节共同支持的观点，再检查段首或段尾是否有句子能概括这些细节。"),
                new Discussion("如果改写时保留了作者原来的专业术语，还需要引号吗？",""),
                new Discussion("我交的主旨写得太像原文，应该怎么改？","保留核心观点但更换句子结构，例如从调查结果出发再说明它支持的观点。保留来源。")),
            "指出课件例段的主旨，并用一句英语概括；再列出一条可支持主旨的细节。",
            "The campus garden supports student wellbeing. Short visits to the garden can provide a break from study.",
            "转述句子 The survey included 120 students，并用括号保留来源 Course Handout。",
            "A total of 120 students participated in the survey (Course Handout).",
            "保留调查人数这一关键信息，调整句式，并在句末注明来源。"),
        "计算机基础", new Course(
            List.of(
                new Unit("变量和数据类型","区分整数、字符串和布尔值，练习显式类型转换。","int('12') + 3 的结果是 15，而 '12' + '3' 得到 '123'。"),
                new Unit("循环与列表","遍历成绩列表，用条件语句统计满足条件的数据。","sum(1 for score in [58, 60, 87] if score >= 60) 的结果是 2。"),
                new Unit("函数与返回值","把重复逻辑抽成函数，用 return 把结果交回调用者。","def percent(count, total): return count / total * 100；建议先检查 total 是否为 0。"),
                new Unit("字典与词频统计","用字典记录出现次数，区分键不存在和键的值为 0。","counts[word] = counts.get(word, 0) + 1；第一次遇到单词时，从 0 开始计数。")),
            List.of(
                new Discussion("为什么统计及格人数时，用 >60 会比用 >=60 少一人？","60 分达到及格线，所以条件要包含等号。先用 [59, 60, 61] 这类边界输入测试。"),
                new Discussion("print 能在终端看到结果，为什么调用函数时还需要 return？",""),
                new Discussion("循环代码运行通过了，但是空列表的输出该写多少？","计数结果是 0；如果计算比例，分母为 0 时最好按需求返回约定值或者抛出明确错误。")),
            "对 [58, 60, 87, 93] 统计及格人数，给出代码并解释 60 分的处理方式。",
            "passed = sum(1 for score in [58, 60, 87, 93] if score >= 60)；结果为 3，60 分计入。",
            "编写 passed_count(scores)，用 return 返回 60 分及以上人数，并给出空列表和含 60 分的测试。",
            "def passed_count(scores): return sum(score >= 60 for score in scores)\npassed_count([]) == 0；passed_count([59, 60, 61]) == 2。",
            "补上两个测试用例，其中一个要覆盖空列表，另一个要覆盖刚好 60 分。"),
        "学术写作", new Course(
            List.of(
                new Unit("研究问题与范围","把宽泛主题改写为能在规定篇幅内回答的问题。","将「校园交通」缩小为「晚自习结束后，接驳车能否缩短学生返宿时间？」。"),
                new Unit("论点与证据","区分个人判断、可验证的证据及二者之间的推理。","论点：接驳车缩短了晚间返宿时间。证据建议比较相同线路与时段的步行用时和乘车总用时。"),
                new Unit("段落组织与过渡","使用主题句、证据与解释结构，让过渡句说明上下段关系。","「然而，平均用时掩盖了等车差异」可以将总体结果过渡到不同时间段的分析。"),
                new Unit("同行反馈与修改","给出具体可操作的反馈，并对照原论点判断修改优先级。","把「论证不够充分」改为「请给出两组返宿用时的样本数和采集日期」。")),
            List.of(
                new Discussion("课堂问卷有 30 份回复，可以直接说全校学生都赞成开接驳车吗？","结论只能覆盖你观测到的样本。写成「在收到的 30 份问卷中……」，再说明样本来自哪些班级。"),
                new Discussion("第三段开头一定要用「首先、其次」这样的连接词吗？",""),
                new Discussion("我这段先给数据再给论点可以吗？","可以，但要让读者看到数据与论点的关系。练习要求先写主题句，是为了检查每段是否有独立中心。")),
            "围绕晚间接驳车写一个论点，列出两种可检验的证据。",
            "论点是接驳车能缩短返宿时间。可比较同线路的步行与乘车总用时，并记录每趟车的等候时间。",
            "写一个 120 字以内的论证段，包含主题句、一条证据和一句论证解释。",
            "晚间接驳车能缩短部分学生的返宿时间。以同一线路连续三天的记录为例，乘车总时间比步行平均少六分钟。由于等候时间会抵消车程优势，结论应限定在本次观测的班次。",
            "写清证据的采集条件，并解释它支持的结论范围。"),
        "大学物理", new Course(
            List.of(
                new Unit("测量误差与有效数字","区分系统误差与随机误差，按仪器精度报告测量值。","最小刻度为 1 mm 的尺读数应保留合适位数，不能把 12.4 cm 写成 12.4000 cm。"),
                new Unit("直线运动和速度图像","用速度—时间图的斜率求加速度，用有符号面积求位移。","速度由 0 m/s 在 4 s 内均匀增至 8 m/s，斜率为 2 m/s²，位移为 16 m。"),
                new Unit("受力分析与牛顿第二定律","先选研究对象与坐标系，画受力图，再沿相应方向列方程。","质量 2 kg 的小车受向右 6 N、向左 2 N 的水平力，合力为 4 N，加速度为 2 m/s²。"),
                new Unit("功和能量守恒","判断力在位移方向的分量，计算功并比较能量变化。","大小 6 N 的力与位移夹角 60°，物体移动 2 m，做功为 6 J。")),
            List.of(
                new Discussion("速度图在时间轴下方时，面积算负的吗？","求位移时是负的，因为速度为负。求路程则把这部分面积取绝对值后与上方区域相加。"),
                new Discussion("水平面上加速时，支持力会跟着加速度变吗？",""),
                new Discussion("用速度—时间图求位移时，斜边长度需要参与计算吗？","不用。线性增速这段的位移等于三角形的面积，底是时间间隔，高是末速度。")),
            "根据速度在 4 s 内由 0 均匀变为 8 m/s 的图像，计算加速度和位移。",
            "加速度为 (8−0)/4=2 m/s²，位移为 4×8÷2=16 m。",
            "画出小车的受力图。已知质量 2 kg、向右拉力 6 N、向左摩擦力 2 N，求水平加速度。",
            "向右为正，水平合力为 6−2=4 N，加速度为 4/2=2 m/s²，方向向右。",
            "在受力图上标注拉力与摩擦力的方向，再写出合力与加速度。")
    );

    private TeachingExamples() {}
}
