import {
    root,api,post,h,btn,area,field,modal,toast,empty,badge
} from './ui.js';

/**
 * 挂载课堂提问与随堂测验面板
 */
export function mountClassroomTools(
    id,
    teacher,
    learner,
    isLive,
    isCurrent
) {
    const address='/live/'+encodeURIComponent(id);

    const host=document.createElement('section');
    host.className='class-tools';

    host.innerHTML=`
    <div class="panel mt">
      <div class="panel-head">
        <h2>随堂测验</h2>
        ${teacher
        ?btn('创建测验','outline-light','button','data-quiz-create')
        :''
    }
      </div>
      <div data-quiz-list>
        ${empty('正在加载测验')}
      </div>
    </div>

    <div class="panel mt">
      <div class="panel-head">
        <h2>课堂提问与答疑</h2>
        ${learner
        ?btn('向老师提问','outline-light','button','data-question-create')
        :''
    }
      </div>
      <div data-question-list>
        ${empty('正在加载课堂问题')}
      </div>
    </div>
  `;

    root.querySelector('.class-shell')?.append(host);

    let stopped=false;
    let timer=0;
    let loading=false;
    let latestQuizzes=[];

    const el=selector=>host.querySelector(selector);

    /**
     * 渲染随堂测验
     */
    function renderQuizzes(items) {
        const box=el('[data-quiz-list]');

        if(!items.length) {
            box.innerHTML=empty(
                '暂无随堂测验',
                teacher
                    ?'可以在课堂中创建选择题，发布后学生即可作答。'
                    :'老师发布随堂测验后，会显示在这里。'
            );
            return;
        }

        box.innerHTML=items.map(q=>{
            const stateLabel=
                q.state==='open'?'答题中':
                    q.state==='closed'?'已结束':
                        '草稿';

            const options=[
                q.option_a,
                q.option_b,
                q.option_c,
                q.option_d
            ];

            const teacherActions=teacher
                ?(
                    q.state==='draft'
                        ?btn(
                            '发布测验',
                            'secondary',
                            'button',
                            `data-quiz-publish="${h(q.id)}"`
                        )
                        :q.state==='open'
                            ?btn(
                                '结束测验',
                                'outline-light',
                                'button',
                                `data-quiz-close="${h(q.id)}"`
                            )
                            :''
                )
                :'';

            const studentAction=
                learner&&q.state==='open'
                    ?(
                        q.selected_option
                            ?'<small>已提交：'+
                            'ABCD'[Number(q.selected_option)-1]+
                            '</small>'
                            :btn(
                                '开始答题',
                                'secondary',
                                'button',
                                `data-quiz-answer="${h(q.id)}"`
                            )
                    )
                    :'';

            const result=
                learner&&q.state==='closed'&&q.selected_option
                    ?`
            <p class="muted">
              你的答案：
              ${'ABCD'[Number(q.selected_option)-1]}
              ·
              ${q.is_correct?'回答正确':'回答错误'}
              · 正确答案：
              ${'ABCD'[Number(q.correct_option)-1]}
            </p>
            ${
                        q.explanation
                            ?`<small>解析：${h(q.explanation)}</small>`
                            :''
                    }
          `
                    :'';

            const stats=
                teacher&&q.state!=='draft'
                    ?`
            <small>
              已答 ${Number(q.answer_count||0)} 人
              · 正确 ${Number(q.correct_count||0)} 人
            </small>
          `
                    :'';
            const answerDetails =
                teacher && q.state === 'closed'
                    ? `
        <div class="mt">
          <h3>学生答题明细</h3>

          ${
                        q.answer_details && q.answer_details.length
                            ? q.answer_details.map(item => {
                                const index = Number(item.selected_option) - 1;

                                const letter =
                                    index >= 0 && index < 4
                                        ? 'ABCD'[index]
                                        : '未作答';

                                const optionText =
                                    index >= 0 && index < 4
                                        ? options[index]
                                        : '';

                                return `
                      <article class="list-item">
                        <div class="item-copy">
                          <b>
                            ${h(item.student_name || '未知学生')}
                            ${item.student_code
                                    ? '（' + h(item.student_code) + '）'
                                    : ''}
                          </b>

                          <small>
                            选择：${letter}
                            ${optionText ? ' · ' + h(optionText) : ''}
                          </small>

                          <small>
                            ${item.is_correct
                                    ? '回答正确'
                                    : '回答错误'}
                          </small>
                        </div>
                      </article>
                    `;
                            }).join('')
                            : '<p class="muted">暂时没有学生提交答案。</p>'
                    }
        </div>
        `
                    : '';
            return `
        <article class="list-item">
          <div class="item-copy">

            <div class="inline">
              <b>${h(q.question)}</b>
              ${badge(
                stateLabel,
                q.state==='open'?'mint':'neutral'
            )}
            </div>

            <ol type="A">
              ${options.map(option=>`
                <li>${h(option)}</li>
              `).join('')}
            </ol>

            ${stats}
            ${answerDetails}
            ${result}

            <div class="actions mt">
              ${teacherActions}
              ${studentAction}
            </div>

          </div>
        </article>
      `;
        }).join('');

        box.querySelectorAll('[data-quiz-publish]')
            .forEach(button=>{
                button.onclick=async()=>{
                    await post(
                        address+'/quizzes/'+
                        encodeURIComponent(button.dataset.quizPublish)+
                        '/publish'
                    );

                    toast('测验已发布');
                    await refresh();
                };
            });

        box.querySelectorAll('[data-quiz-close]')
            .forEach(button=>{
                button.onclick=async()=>{
                    await post(
                        address+'/quizzes/'+
                        encodeURIComponent(button.dataset.quizClose)+
                        '/close'
                    );

                    toast('测验已结束');
                    await refresh();
                };
            });

        box.querySelectorAll('[data-quiz-answer]')
            .forEach(button=>{
                button.onclick=()=>{
                    answerQuiz(button.dataset.quizAnswer);
                };
            });
    }

    /**
     * 创建随堂测验
     */
    function createQuiz() {
        if(!isLive()) {
            toast('请先开始课堂，再创建和发布随堂测验','error');
            return;
        }

        const content=
            field('题目','question','text','')+
            field('选项 A','optionA','text','')+
            field('选项 B','optionB','text','')+
            field('选项 C','optionC','text','')+
            field('选项 D','optionD','text','')+
            field(
                '正确答案（填写 1、2、3 或 4）',
                'correctOption',
                'number',
                '1',
                {extra:'min="1" max="4"'}
            )+
            area(
                '答案解析（可选）',
                'explanation',
                '',
                false,
                1200
            );

        modal(
            '创建随堂测验',
            content,
            async value=>{
                if(!isLive()) {
                    throw new Error('课堂已结束，不能创建测验');
                }

                await post(address+'/quizzes',value);

                toast('测验已创建为草稿');
                await refresh();
            },
            '保存测验'
        );
    }

    /**
     * 学生答题
     */
    function answerQuiz(quizId) {
        const item=latestQuizzes.find(q=>q.id===quizId);

        if(!item)return;

        const options=[
            item.option_a,
            item.option_b,
            item.option_c,
            item.option_d
        ];

        const content=
            `<p><b>${h(item.question)}</b></p>`+
            options.map((option,index)=>`
        <label class="check">
          <input
            type="radio"
            name="selectedOption"
            value="${index+1}"
            ${index===0?'required':''}
          >
          ${'ABCD'[index]}. ${h(option)}
        </label>
      `).join('');

        modal(
            '提交随堂测验',
            content,
            async value=>{
                const selected=Number(value.selectedOption);

                if(!selected) {
                    throw new Error('请先选择一个答案');
                }

                await post(
                    address+'/quizzes/'+
                    encodeURIComponent(quizId)+
                    '/answer',
                    {selectedOption:selected}
                );

                toast('答案已提交');
                await refresh();
            },
            '提交答案'
        );
    }

    /**
     * 渲染课堂问题
     */
    function renderQuestions(items) {
        const box=el('[data-question-list]');

        if(!items.length) {
            box.innerHTML=empty(
                '暂无课堂提问',
                learner
                    ?'遇到不理解的内容，可以向老师提问。'
                    :'学生提交的问题会显示在这里。'
            );
            return;
        }

        box.innerHTML=items.map(q=>`
      <article class="list-item">
        <div class="item-copy">

          <b>${h(q.body)}</b>

          <small>
            ${h(q.student_name||'学生')}
            ·
            ${h(String(q.created||'').replace('T',' ').slice(0,16))}
          </small>

          ${
            q.answer
                ?`<p><b>教师回复：</b>${h(q.answer)}</p>`
                :teacher
                    ?btn(
                        '回复问题',
                        'outline-light',
                        'button',
                        `data-question-answer="${h(q.id)}"`
                    )
                    :`<small>${q.personal?'仅自己可见':'等待老师回复'}</small>`
        }

        </div>
      </article>
    `).join('');

        box.querySelectorAll('[data-question-answer]')
            .forEach(button=>{
                button.onclick=()=>{
                    const question=items.find(
                        q=>q.id===button.dataset.questionAnswer
                    );

                    if(!question)return;

                    modal(
                        '回复学生问题',
                        area('回复内容','answer','',true,2000),
                        async value=>{
                            await post(
                                address+'/questions/'+
                                encodeURIComponent(question.id)+
                                '/answer',
                                value
                            );

                            toast('回复已发送');
                            await refresh();
                        },
                        '发送回复'
                    );
                };
            });
    }

    /**
     * 学生向老师提问
     */
    function askQuestion() {
        if(!isLive()) {
            toast('请在课堂进行时提问','error');
            return;
        }

        modal(
            '向老师提问',
            area('问题内容','body','',true,1200),
            async value=>{
                if(!isLive()) {
                    throw new Error('课堂已结束，暂时不能提交问题');
                }

                await post(address+'/questions',value);

                toast('问题已提交');
                await refresh();
            },
            '提交问题'
        );
    }

    /**
     * 刷新课堂数据
     */
    async function refresh() {
        if(stopped||loading||!isCurrent())return;

        loading=true;

        try {
            const [quizData,questionData]=await Promise.all([
                api(address+'/quizzes'),
                api(address+'/questions')
            ]);

            if(stopped||!isCurrent())return;

            latestQuizzes=quizData.items||[];

            renderQuizzes(latestQuizzes);
            renderQuestions(questionData.items||[]);

            if(teacher&&!isLive()) {
                host.querySelectorAll(
                    '[data-quiz-create],[data-quiz-publish]'
                ).forEach(button=>{
                    button.disabled=true;
                });
            }

        } catch(err) {
            if(!stopped) {
                el('[data-quiz-list]').textContent=err.message;
                el('[data-question-list]').textContent=err.message;
            }

        } finally {
            loading=false;
        }
    }

    el('[data-quiz-create]')
        ?.addEventListener('click',createQuiz);

    el('[data-question-create]')
        ?.addEventListener('click',askQuestion);

    refresh();

    const tick=async()=>{
        await refresh();

        if(!stopped) {
            timer=window.setTimeout(tick,2500);
        }
    };

    timer=window.setTimeout(tick,2500);

    return ()=>{
        stopped=true;
        window.clearTimeout(timer);
        host.remove();
    };
}